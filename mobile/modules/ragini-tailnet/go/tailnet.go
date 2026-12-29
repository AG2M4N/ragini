// Package tailnet embeds a Tailscale node inside the Ragini mobile app, so the
// app can reach the clinic server over the tailnet without the separate
// Tailscale app being installed or switched on.
//
// It is compiled for iOS and Android with `gomobile bind` (see ../build.sh),
// which is why the exported API is a handful of functions that take and return
// only strings, ints and errors.
//
// How the app uses it:
//
//  1. Start(stateDir, hostname) brings up an in-process Tailscale node. Nothing
//     is installed system-wide and no VPN permission is needed: the node runs in
//     userspace and only this app's traffic goes through it.
//  2. State() reports where it is. On a fresh install that is "NeedsLogin" with
//     an authUrl; the app opens that URL in the browser and the user signs in
//     to the tailnet once. After that the state is "Running".
//  3. Proxy("http://server.tailnet.ts.net:8000") returns a base URL on
//     127.0.0.1 that forwards every request to that server through the node.
//     The app simply uses it as its API base URL — fetch, file downloads and
//     anything else URL-based work unchanged.
package tailnet

import (
	"context"
	"crypto/rand"
	"encoding/hex"
	"encoding/json"
	"errors"
	"fmt"
	"net"
	"net/http"
	"net/http/httptrace"
	"net/http/httputil"
	"net/url"
	"os"
	"path/filepath"
	"regexp"
	"runtime"
	"runtime/debug"
	"strings"
	"sync"
	"sync/atomic"
	"time"

	"tailscale.com/client/local"
	"tailscale.com/tsnet"
)

var (
	mu      sync.Mutex
	srv     *tsnet.Server
	lc      *local.Client
	proxies = map[string]*proxy{} // keyed by target base URL
	logs    = newLogRing(300)
)

// Start brings the embedded node up. It is safe to call more than once; later
// calls are no-ops while the node is running. stateDir must be a private,
// persistent directory of the app — it holds the node's identity, so the user
// stays signed in across launches. hostname is how this phone appears in the
// Tailscale admin console.
func Start(stateDir, hostname string) (err error) {
	mu.Lock()
	defer mu.Unlock()
	if srv != nil {
		return nil
	}
	if stateDir == "" {
		return errors.New("tailnet: stateDir is required")
	}
	logs.keepIn(filepath.Join(stateDir, "ragini-tailnet.log"))
	// Tailscale panics about some things an app cannot help. Without this, that
	// would close the whole app instead of showing what is wrong.
	defer func() {
		if r := recover(); r != nil {
			logs.logf("tailnet: start panicked: %v\n%s", r, debug.Stack())
			err = fmt.Errorf("tailnet: start: %v", r)
		}
	}()
	if runtime.GOOS == "android" {
		if err := useDirs(stateDir); err != nil {
			return fmt.Errorf("tailnet: start: %w", err)
		}
	}
	s := &tsnet.Server{
		Dir:      stateDir,
		Hostname: hostname,
		Logf:     logs.logf,
		UserLogf: logs.logf,
	}
	if err := s.Start(); err != nil {
		s.Close()
		return fmt.Errorf("tailnet: start: %w", err)
	}
	c, err := s.LocalClient()
	if err != nil {
		s.Close()
		return fmt.Errorf("tailnet: local client: %w", err)
	}
	srv, lc = s, c
	return nil
}

// useDirs tells Go and Tailscale to keep their files under stateDir. Android
// gives an app's process no home or temporary directory, and what the app sets
// with setenv does not reach Go, which has its own copy of the environment.
func useDirs(stateDir string) error {
	tmp := filepath.Join(stateDir, "tmp")
	if err := os.MkdirAll(tmp, 0o700); err != nil {
		return err
	}
	for name, dir := range map[string]string{
		"HOME": stateDir, "TMPDIR": tmp, "TS_LOGS_DIR": stateDir,
	} {
		if err := os.Setenv(name, dir); err != nil {
			return err
		}
	}
	return nil
}

// status is what State returns, as JSON.
type status struct {
	// State is Tailscale's backend state — "NoState", "NeedsLogin",
	// "NeedsMachineAuth", "Starting", "Running", "Stopped" — or "Off" when
	// Start has not been called.
	State string `json:"state"`
	// AuthURL is set while State is "NeedsLogin": open it in a browser to sign
	// this phone in to the tailnet.
	AuthURL  string   `json:"authUrl"`
	Hostname string   `json:"hostname"`
	Tailnet  string   `json:"tailnet"`
	IP       string   `json:"ip"`
	Health   []string `json:"health"`
	Error    string   `json:"error"`
}

// State reports the node's current state as a JSON object (see status). It
// never returns an error: problems are reported in the "error" field so the
// app can show them.
func State() string {
	mu.Lock()
	c := lc
	mu.Unlock()

	st := status{State: "Off", Health: []string{}}
	if c != nil {
		ctx, cancel := context.WithTimeout(context.Background(), 3*time.Second)
		defer cancel()
		s, err := c.StatusWithoutPeers(ctx)
		if err != nil {
			st.State = "Starting"
			st.Error = err.Error()
		} else {
			st.State = s.BackendState
			st.AuthURL = s.AuthURL
			if s.Health != nil {
				st.Health = s.Health
			}
			if s.Self != nil {
				st.Hostname = s.Self.HostName
			}
			if s.CurrentTailnet != nil {
				st.Tailnet = s.CurrentTailnet.Name
			}
			if len(s.TailscaleIPs) > 0 {
				st.IP = s.TailscaleIPs[0].String()
			}
		}
	}
	b, _ := json.Marshal(st)
	return string(b)
}

// Proxy starts (or returns the already-running) local forwarder for a server
// on the tailnet. targetBaseURL is the server as it is addressed inside the
// tailnet, e.g. "http://desktop-abc.tailnet-name.ts.net:8000". The result is a
// base URL on 127.0.0.1 to use in its place.
//
// The returned URL contains a random path segment. Loopback ports are visible
// to every app on a phone, so without it any other app could reach the clinic
// server through this one; requests that do not carry the segment get a 404.
func Proxy(targetBaseURL string) (string, error) {
	mu.Lock()
	defer mu.Unlock()
	if srv == nil {
		return "", errors.New("tailnet: not started")
	}
	if p, ok := proxies[targetBaseURL]; ok {
		return p.baseURL(), nil
	}
	logs.logf("tailnet: starting the forwarder to %s", targetBaseURL)
	target, err := url.Parse(targetBaseURL)
	if err != nil || target.Host == "" || (target.Scheme != "http" && target.Scheme != "https") {
		return "", fmt.Errorf("tailnet: %q is not an http(s) URL", targetBaseURL)
	}
	p, err := newProxy(srv, target)
	if err != nil {
		return "", err
	}
	proxies[targetBaseURL] = p
	return p.baseURL(), nil
}

// Resume must be called when the app returns to the foreground, and may be
// called whenever the app suspects the connection. iOS takes listening sockets
// away from a suspended app, which leaves the forwarder's port dead; this
// reopens it (on the same port when the system allows, so the base URL usually
// does not change) and nudges Tailscale to re-check its own sockets.
//
// A forwarder that still answers is left completely alone: reopening it would
// cut off every request in progress. It returns the current base URL for
// targetBaseURL, or "" if there is no forwarder for it.
func Resume(targetBaseURL string) string {
	mu.Lock()
	defer mu.Unlock()
	p, ok := proxies[targetBaseURL]
	if ok && p.alive() {
		return p.baseURL()
	}
	// Either nothing is being forwarded yet, or the system closed our socket —
	// and then the node's own sockets went the same way.
	if lc != nil {
		ctx, cancel := context.WithTimeout(context.Background(), 2*time.Second)
		_ = lc.DebugAction(ctx, "rebind")
		cancel()
	}
	if !ok {
		return ""
	}
	if err := p.reopen(); err != nil {
		logs.logf("tailnet: reopening forwarder: %v", err)
	} else {
		logs.logf("tailnet: the forwarder's socket was gone; reopened on port %d", p.port)
	}
	return p.baseURL()
}

// Logout signs this phone out of the tailnet. State goes back to "NeedsLogin".
func Logout() error {
	mu.Lock()
	c := lc
	mu.Unlock()
	if c == nil {
		return errors.New("tailnet: not started")
	}
	ctx, cancel := context.WithTimeout(context.Background(), 10*time.Second)
	defer cancel()
	return c.Logout(ctx)
}

// Stop shuts the node and its forwarders down. Start can be called again.
func Stop() {
	mu.Lock()
	defer mu.Unlock()
	for k, p := range proxies {
		p.close()
		delete(proxies, k)
	}
	if srv != nil {
		srv.Close()
	}
	srv, lc = nil, nil
}

// Logs returns the node's most recent log lines, newest last, for a
// diagnostics screen.
func Logs() string {
	return logs.String()
}

// ── forwarder ────────────────────────────────────────────────────────────────

type proxy struct {
	token   string
	handler http.Handler
	tr      *http.Transport

	ln   net.Listener
	hs   *http.Server
	port int
}

func newProxy(s *tsnet.Server, target *url.URL) (*proxy, error) {
	raw := make([]byte, 16)
	if _, err := rand.Read(raw); err != nil {
		return nil, err
	}
	p := &proxy{token: hex.EncodeToString(raw)}
	p.tr = &http.Transport{
		// Every outgoing connection is made through the embedded node, which
		// also resolves MagicDNS names.
		DialContext: func(ctx context.Context, network, addr string) (net.Conn, error) {
			// Fail in good time with a reason, rather than leave the app
			// waiting for its own, longer, timeout.
			ctx, cancel := context.WithTimeout(ctx, 15*time.Second)
			defer cancel()
			return s.Dial(ctx, network, addr)
		},
		MaxIdleConns: 8,
		// All requests go to one server; Go keeps only 2 idle connections per
		// host by default, so a screen's third request would always reconnect.
		MaxIdleConnsPerHost: 8,
		// A little less than the server's own limit (75 s).
		IdleConnTimeout:       60 * time.Second,
		TLSHandshakeTimeout:   15 * time.Second,
		ExpectContinueTimeout: time.Second,
	}
	rp := &httputil.ReverseProxy{
		Transport: p.tr,
		Rewrite: func(r *httputil.ProxyRequest) {
			r.SetURL(target)
			r.Out.Host = target.Host
		},
		ErrorHandler: func(w http.ResponseWriter, _ *http.Request, err error) {
			logs.logf("tailnet: forwarding failed: %v", err)
			w.Header().Set("Content-Type", "application/json")
			w.WriteHeader(http.StatusBadGateway)
			json.NewEncoder(w).Encode(map[string]string{
				"detail": "Could not reach the clinic server over Tailscale: " + err.Error(),
			})
		},
	}
	prefix := "/" + p.token
	strip := http.StripPrefix(prefix, rp)
	p.handler = http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if r.URL.Path != prefix && !strings.HasPrefix(r.URL.Path, prefix+"/") {
			http.NotFound(w, r)
			return
		}
		timed(strip, prefix).ServeHTTP(w, r)
	})
	if err := p.listen(0); err != nil {
		return nil, err
	}
	return p, nil
}

// timed logs how long each request took and why: whether it had to open a new
// connection, when the server's reply began, and when it was complete. The log
// must not hold patient details, so the query (names, phone numbers) is left
// out and record numbers are masked.
func timed(next http.Handler, prefix string) http.Handler {
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		start := time.Now()
		// Milliseconds. Atomic: a cancelled request can still be reporting.
		var conn, first atomic.Int64
		var reused atomic.Bool
		trace := &httptrace.ClientTrace{
			GotConn: func(i httptrace.GotConnInfo) {
				conn.Store(time.Since(start).Milliseconds())
				reused.Store(i.Reused)
			},
			GotFirstResponseByte: func() { first.Store(time.Since(start).Milliseconds()) },
		}
		c := &countingWriter{ResponseWriter: w, status: http.StatusOK}
		next.ServeHTTP(c, r.WithContext(httptrace.WithClientTrace(r.Context(), trace)))
		how := "new connection"
		if reused.Load() {
			how = "reused connection"
		}
		logs.logf("tailnet: %s %s %d, %d bytes: %s after %d ms, reply after %d ms, done after %d ms",
			r.Method, digits.ReplaceAllString(strings.TrimPrefix(r.URL.Path, prefix), "#"),
			c.status, c.bytes, how, conn.Load(), first.Load(), time.Since(start).Milliseconds())
	})
}

var digits = regexp.MustCompile(`[0-9]+`)

type countingWriter struct {
	http.ResponseWriter
	status int
	bytes  int64
}

func (c *countingWriter) WriteHeader(status int) {
	c.status = status
	c.ResponseWriter.WriteHeader(status)
}

func (c *countingWriter) Write(b []byte) (int, error) {
	n, err := c.ResponseWriter.Write(b)
	c.bytes += int64(n)
	return n, err
}

// Unwrap lets the reverse proxy reach Flush on the real writer.
func (c *countingWriter) Unwrap() http.ResponseWriter { return c.ResponseWriter }

func (p *proxy) baseURL() string {
	return fmt.Sprintf("http://127.0.0.1:%d/%s", p.port, p.token)
}

func (p *proxy) listen(port int) error {
	ln, err := net.Listen("tcp4", fmt.Sprintf("127.0.0.1:%d", port))
	if err != nil {
		return err
	}
	p.ln = ln
	p.port = ln.Addr().(*net.TCPAddr).Port
	p.hs = &http.Server{Handler: p.handler, ReadHeaderTimeout: 15 * time.Second}
	go p.hs.Serve(ln)
	return nil
}

// alive reports whether the forwarder's port still accepts connections.
func (p *proxy) alive() bool {
	if p.hs == nil {
		return false
	}
	c, err := net.DialTimeout("tcp4", fmt.Sprintf("127.0.0.1:%d", p.port), 300*time.Millisecond)
	if err != nil {
		return false
	}
	c.Close()
	return true
}

// reopen replaces the listening socket, keeping the port if it can.
func (p *proxy) reopen() error {
	p.close()
	old := p.port
	var err error
	for i := 0; i < 5; i++ {
		if err = p.listen(old); err == nil {
			return nil
		}
		time.Sleep(50 * time.Millisecond)
	}
	return p.listen(0)
}

func (p *proxy) close() {
	if p.hs != nil {
		p.hs.Close() // also closes the listener
		p.hs, p.ln = nil, nil
	}
	p.tr.CloseIdleConnections()
}

// ── log ring ─────────────────────────────────────────────────────────────────

type logRing struct {
	mu    sync.Mutex
	lines []string
	last  string // last message, without its timestamp
	max   int
	file  *os.File // also kept on disk, so a developer can read it off the phone
	size  int64
}

// keepIn also writes the log to a file, which survives the app being closed.
// The file starts afresh once it passes 512 KB.
func (l *logRing) keepIn(path string) {
	l.mu.Lock()
	defer l.mu.Unlock()
	if l.file != nil {
		return
	}
	f, err := os.OpenFile(path, os.O_CREATE|os.O_WRONLY|os.O_APPEND, 0o600)
	if err != nil {
		return
	}
	if info, err := f.Stat(); err == nil {
		l.size = info.Size()
	}
	l.file = f
}

func newLogRing(max int) *logRing { return &logRing{max: max} }

func (l *logRing) logf(format string, args ...any) {
	msg := strings.TrimRight(fmt.Sprintf(format, args...), "\n")
	l.mu.Lock()
	// While waiting for sign-in, tsnet repeats the same "go to <url>" line every
	// few seconds; left alone it would push everything useful out of the ring.
	if msg == l.last {
		l.mu.Unlock()
		return
	}
	l.last = msg
	l.lines = append(l.lines, time.Now().Format("15:04:05 ")+msg)
	if l.file != nil {
		if l.size > 512<<10 {
			l.file.Truncate(0)
			l.file.Seek(0, 0)
			l.size = 0
		}
		n, _ := l.file.WriteString(time.Now().Format("2006-01-02 15:04:05 ") + msg + "\n")
		l.size += int64(n)
	}
	if len(l.lines) > l.max {
		l.lines = l.lines[len(l.lines)-l.max:]
	}
	l.mu.Unlock()
}

func (l *logRing) String() string {
	l.mu.Lock()
	defer l.mu.Unlock()
	return strings.Join(l.lines, "\n")
}
