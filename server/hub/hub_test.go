package hub

import (
	"net/http"
	"net/http/httptest"
	"strings"
	"testing"
	"time"

	"github.com/gorilla/websocket"
)

func TestCloseAllClosesConnectionsAcrossRooms(t *testing.T) {
	upgrader := websocket.Upgrader{CheckOrigin: func(*http.Request) bool { return true }}
	serverConns := make(chan *websocket.Conn, 2)
	closed := make(chan struct{}, 2)
	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		conn, err := upgrader.Upgrade(w, r, nil)
		if err != nil {
			return
		}
		serverConns <- conn
		_, _, _ = conn.ReadMessage()
		_ = conn.Close()
		closed <- struct{}{}
	}))
	defer srv.Close()

	url := "ws" + strings.TrimPrefix(srv.URL, "http")
	clients := make([]*websocket.Conn, 0, 2)
	for i := 0; i < 2; i++ {
		client, _, err := websocket.DefaultDialer.Dial(url, nil)
		if err != nil {
			t.Fatalf("dial client %d: %v", i, err)
		}
		clients = append(clients, client)
		defer client.Close()
	}

	h := NewHub()
	h.Attach("AAAAAA", "member-a", <-serverConns)
	h.Attach("BBBBBB", "member-b", <-serverConns)

	h.CloseAll()

	if got := h.ActiveCodes(); len(got) != 0 {
		t.Fatalf("expected no active rooms after CloseAll, got %v", got)
	}
	if got := h.MembersOnline("AAAAAA"); len(got) != 0 {
		t.Fatalf("expected room A to have no online members, got %v", got)
	}
	if got := h.MembersOnline("BBBBBB"); len(got) != 0 {
		t.Fatalf("expected room B to have no online members, got %v", got)
	}

	for i := 0; i < 2; i++ {
		select {
		case <-closed:
		case <-time.After(time.Second):
			t.Fatalf("server connection %d was not closed", i)
		}
	}
}

func TestDetachOnlyRemovesCurrentConnection(t *testing.T) {
	h := NewHub()
	oldConn, _ := h.AttachDeferredClose("AAAAAA", "member", nil)
	newConn, previous := h.AttachDeferredClose("AAAAAA", "member", nil)
	if previous != oldConn {
		t.Fatal("replacement did not return the previous connection")
	}
	if h.Detach("AAAAAA", "member", oldConn) {
		t.Fatal("a replaced connection must not detach the current socket")
	}
	if got := h.MembersOnline("AAAAAA"); len(got) != 1 || got[0] != "member" {
		t.Fatalf("replacement disappeared after old detach: %v", got)
	}
	if !h.Detach("AAAAAA", "member", newConn) {
		t.Fatal("current connection should detach successfully")
	}
	if got := h.MembersOnline("AAAAAA"); len(got) != 0 {
		t.Fatalf("expected no members after current detach, got %v", got)
	}
}

func TestIsCurrentTracksSocketReplacement(t *testing.T) {
	h := NewHub()
	oldConn, _ := h.AttachDeferredClose("AAAAAA", "member", nil)
	if !h.IsCurrent("AAAAAA", "member", oldConn) {
		t.Fatal("newly attached socket should be current")
	}

	newConn, previous := h.AttachDeferredClose("AAAAAA", "member", nil)
	if previous != oldConn {
		t.Fatal("replacement did not return the previous connection")
	}
	if h.IsCurrent("AAAAAA", "member", oldConn) {
		t.Fatal("replaced socket must no longer be current")
	}
	if !h.IsCurrent("AAAAAA", "member", newConn) {
		t.Fatal("replacement socket should be current")
	}
	if h.IsCurrent("AAAAAA", "other-member", newConn) {
		t.Fatal("socket must not be current for a different member")
	}
	if !h.Detach("AAAAAA", "member", newConn) {
		t.Fatal("current socket should detach")
	}
	if h.IsCurrent("AAAAAA", "member", newConn) {
		t.Fatal("detached socket must no longer be current")
	}
}
