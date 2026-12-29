package tailnet

import (
	"io"
	"net/http"
	"net/http/httptest"
	"os"
	"path/filepath"
	"strings"
	"testing"

	"tailscale.com/logpolicy"
	"tailscale.com/types/logger"
)

// The forwarder must only be reopened when its socket is really gone:
// reopening a healthy one cuts off the requests in progress.
func TestForwarderAliveAndReopen(t *testing.T) {
	p := &proxy{token: "t", handler: http.NotFoundHandler(), tr: &http.Transport{}}
	if p.alive() {
		t.Fatal("alive before listening")
	}
	if err := p.listen(0); err != nil {
		t.Fatal(err)
	}
	port := p.port
	if !p.alive() {
		t.Fatal("not alive while listening")
	}

	p.close() // what a suspended iOS app comes back to
	if p.alive() {
		t.Fatal("alive after its socket was closed")
	}
	if err := p.reopen(); err != nil {
		t.Fatal(err)
	}
	defer p.close()
	if !p.alive() {
		t.Fatal("not alive after reopening")
	}
	if p.port != port {
		t.Errorf("port changed from %d to %d; the base URL should normally stay the same", port, p.port)
	}
}

// The request log is read off phones for diagnosis, so it must never contain
// what was searched for or whose record was opened.
func TestRequestLogHasNoPatientDetails(t *testing.T) {
	h := timed(http.HandlerFunc(func(w http.ResponseWriter, _ *http.Request) {
		w.WriteHeader(http.StatusTeapot)
		io.WriteString(w, "hello")
	}), "/secret")
	r := httptest.NewRequest("GET", "/secret/records/4711/history?search=Asha&phone=98765", nil)
	h.ServeHTTP(httptest.NewRecorder(), r)

	line := logs.String()
	if !strings.Contains(line, "GET /records/#/history 418, 5 bytes") {
		t.Errorf("unexpected log line: %q", line)
	}
	for _, private := range []string{"4711", "Asha", "98765", "secret"} {
		if strings.Contains(line, private) {
			t.Errorf("the log contains %q: %q", private, line)
		}
	}
}

// On Android an app's process has none of these set, and Tailscale panics when
// it finds no directory for its logs.
func TestTailscaleFindsItsDirectories(t *testing.T) {
	for _, name := range []string{"HOME", "TMPDIR", "TS_LOGS_DIR", "XDG_CACHE_HOME"} {
		t.Setenv(name, "") // restores it afterwards
		os.Unsetenv(name)
	}
	state := t.TempDir()
	if err := useDirs(state); err != nil {
		t.Fatal(err)
	}
	if got := logpolicy.LogsDir(logger.Discard); got != state {
		t.Errorf("logs go to %q, not to %q", got, state)
	}
	if got := os.TempDir(); got != filepath.Join(state, "tmp") {
		t.Errorf("temporary directory is %q", got)
	}
	if _, err := os.MkdirTemp("", "x"); err != nil {
		t.Error(err)
	}
}
