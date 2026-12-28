// tailnet-demo runs the app's embedded-Tailscale core on a desktop, to test it
// without a phone. It starts a node, prints the sign-in link if one is needed,
// and then forwards a local port to a server on the tailnet.
//
//	go run ./cmd/tailnet-demo -target http://server.tailnet-name.ts.net:8000
//
// The node's identity is kept in -dir, so the sign-in is only needed once.
package main

import (
	"encoding/json"
	"flag"
	"fmt"
	"io"
	"net/http"
	"os"
	"os/signal"
	"strings"
	"time"

	"ragini/tailnet"
)

func main() {
	dir := flag.String("dir", "", "directory for the node's state (required)")
	host := flag.String("hostname", "ragini-demo", "name shown in the Tailscale admin console")
	target := flag.String("target", "", "server base URL inside the tailnet, e.g. http://host.tailnet.ts.net:8000")
	probe := flag.String("probe", "/docs", "path to request through the forwarder once connected")
	verbose := flag.Bool("v", false, "also print the node's own log lines")
	flag.Parse()
	if *dir == "" {
		fmt.Fprintln(os.Stderr, "-dir is required")
		os.Exit(2)
	}
	if err := os.MkdirAll(*dir, 0o700); err != nil {
		fatal(err)
	}
	if err := tailnet.Start(*dir, *host); err != nil {
		fatal(err)
	}
	defer tailnet.Stop()

	interrupt := make(chan os.Signal, 1)
	signal.Notify(interrupt, os.Interrupt)

	if *verbose {
		go func() {
			seen := ""
			for range time.Tick(2 * time.Second) {
				lines := strings.Split(tailnet.Logs(), "\n")
				start := 0
				for i, l := range lines {
					if l == seen {
						start = i + 1
					}
				}
				for _, l := range lines[start:] {
					fmt.Println("  log:", l)
				}
				if len(lines) > 0 {
					seen = lines[len(lines)-1]
				}
			}
		}()
	}

	var last, shownURL string
	for {
		var st struct {
			State, AuthURL, Hostname, Tailnet, IP, Error string
		}
		json.Unmarshal([]byte(tailnet.State()), &st)
		if st.State != last {
			fmt.Printf("state: %s %s\n", st.State, st.Error)
			last = st.State
		}
		if st.AuthURL != "" && st.AuthURL != shownURL {
			fmt.Printf("SIGN IN: open this link in a browser: %s\n", st.AuthURL)
			shownURL = st.AuthURL
		}
		if st.State == "Running" {
			fmt.Printf("connected as %s (%s) on tailnet %s\n", st.Hostname, st.IP, st.Tailnet)
			break
		}
		select {
		case <-interrupt:
			return
		case <-time.After(time.Second):
		}
	}

	if *target == "" {
		fmt.Println("no -target given; stopping here")
		return
	}
	base, err := tailnet.Proxy(*target)
	if err != nil {
		fatal(err)
	}
	fmt.Printf("forwarder: %s  ->  %s\n", base, *target)

	get := func(u string) {
		c := http.Client{Timeout: 30 * time.Second}
		r, err := c.Get(u)
		if err != nil {
			fmt.Printf("GET %s: %v\n", u, err)
			return
		}
		defer r.Body.Close()
		b, _ := io.ReadAll(io.LimitReader(r.Body, 200))
		fmt.Printf("GET %s: %s, first bytes: %q\n", u, r.Status, b)
	}
	get(base + *probe)
	// Without the secret path segment the forwarder must refuse.
	get(base[:len(base)-33] + *probe)

	fmt.Println("forwarder running; Ctrl+C to stop")
	<-interrupt
}

func fatal(err error) {
	fmt.Fprintln(os.Stderr, "error:", err)
	os.Exit(1)
}
