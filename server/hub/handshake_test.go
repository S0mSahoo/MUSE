package hub

import (
	"net/http"
	"net/http/httptest"
	"strings"
	"testing"
	"time"

	"github.com/gorilla/websocket"
)

func TestHandshakeSafeConnWritesWelcomeBeforeQueuedBroadcasts(t *testing.T) {
	upgrader := websocket.Upgrader{CheckOrigin: func(*http.Request) bool { return true }}
	connections := make(chan *SafeConn, 1)
	finishServer := make(chan struct{})
	defer close(finishServer)
	server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		conn, err := upgrader.Upgrade(w, r, nil)
		if err != nil {
			return
		}
		safe := NewHandshakeSafeConn(conn)
		connections <- safe
		<-finishServer
		_ = safe.Close()
	}))
	defer server.Close()

	url := "ws" + strings.TrimPrefix(server.URL, "http")
	client, _, err := websocket.DefaultDialer.Dial(url, nil)
	if err != nil {
		t.Fatalf("dial client: %v", err)
	}
	defer client.Close()
	safe := <-connections

	type receivedFrame struct {
		frame map[string]interface{}
		err   error
	}
	received := make(chan receivedFrame, 2)
	go func() {
		for i := 0; i < 2; i++ {
			var frame map[string]interface{}
			err := client.ReadJSON(&frame)
			received <- receivedFrame{frame: frame, err: err}
			if err != nil {
				return
			}
		}
	}()

	broadcastStarted := make(chan struct{})
	broadcastDone := make(chan error, 1)
	go func() {
		close(broadcastStarted)
		broadcastDone <- safe.WriteJSON(map[string]interface{}{"type": "state"})
	}()
	<-broadcastStarted

	// A concurrent heartbeat/member broadcast must wait until welcome has been
	// fully written; a frame arriving first can be applied before the client has
	// learned its member identity and party snapshot.
	select {
	case early := <-received:
		t.Fatalf("received a broadcast before welcome: frame=%v err=%v", early.frame, early.err)
	case <-time.After(100 * time.Millisecond):
	}

	if err := safe.WriteHandshakeJSON(map[string]interface{}{"type": "welcome"}); err != nil {
		t.Fatalf("write welcome: %v", err)
	}

	select {
	case first := <-received:
		if first.err != nil {
			t.Fatalf("read welcome: %v", first.err)
		}
		if first.frame["type"] != "welcome" {
			t.Fatalf("first frame type = %v, want welcome", first.frame["type"])
		}
	case <-time.After(2 * time.Second):
		t.Fatal("timed out waiting for welcome frame")
	}

	select {
	case second := <-received:
		if second.err != nil {
			t.Fatalf("read queued broadcast: %v", second.err)
		}
		if second.frame["type"] != "state" {
			t.Fatalf("second frame type = %v, want state", second.frame["type"])
		}
	case <-time.After(2 * time.Second):
		t.Fatal("timed out waiting for queued broadcast")
	}

	select {
	case err := <-broadcastDone:
		if err != nil {
			t.Fatalf("queued broadcast write: %v", err)
		}
	case <-time.After(2 * time.Second):
		t.Fatal("queued broadcast did not finish after welcome")
	}

}
