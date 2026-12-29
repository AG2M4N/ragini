package tailnet

import (
	"net/http"
	"testing"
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
