package hub

import (
	"sync"
	"time"

	"github.com/gorilla/websocket"
)

// SafeConn wraps *websocket.Conn with a mutex to prevent concurrent write panic.
type SafeConn struct {
	mu        sync.Mutex
	conn      *websocket.Conn
	ready     chan struct{}
	readyOnce sync.Once
}

func newSafeConn(conn *websocket.Conn, waitForHandshake bool) *SafeConn {
	sc := &SafeConn{conn: conn, ready: make(chan struct{})}
	if !waitForHandshake {
		sc.releaseHandshake()
	}
	return sc
}

// NewSafeConn creates a connection that is immediately eligible for hub writes.
func NewSafeConn(conn *websocket.Conn) *SafeConn {
	return newSafeConn(conn, false)
}

// NewHandshakeSafeConn creates a connection that holds hub writes until its
// first welcome frame has been written. A newly attached member must always
// learn its identity and initial snapshot before state, queue, or member updates.
func NewHandshakeSafeConn(conn *websocket.Conn) *SafeConn {
	return newSafeConn(conn, true)
}

func (s *SafeConn) releaseHandshake() {
	s.readyOnce.Do(func() { close(s.ready) })
}

func (s *SafeConn) writeJSON(v interface{}) error {
	s.mu.Lock()
	defer s.mu.Unlock()
	_ = s.conn.SetWriteDeadline(time.Now().Add(5 * time.Second))
	return s.conn.WriteJSON(v)
}

// WriteHandshakeJSON sends the first welcome frame, then releases writes queued
// by concurrent hub broadcasts. Those frames will be delivered after welcome.
func (s *SafeConn) WriteHandshakeJSON(v interface{}) error {
	defer s.releaseHandshake()
	return s.writeJSON(v)
}

func (s *SafeConn) WriteJSON(v interface{}) error {
	<-s.ready
	return s.writeJSON(v)
}

func (s *SafeConn) Close() error {
	s.mu.Lock()
	defer s.mu.Unlock()
	err := s.conn.Close()
	// Only release queued writers after the socket is closed. Otherwise a
	// connection removed before welcome could briefly emit state without ever
	// sending its handshake frame.
	s.releaseHandshake()
	return err
}

// Hub coordinates active WebSocket connections across rooms.
type Hub struct {
	mu      sync.RWMutex
	sockets map[string]map[string]*SafeConn // code -> memberId -> SafeConn
}

func NewHub() *Hub {
	return &Hub{
		sockets: make(map[string]map[string]*SafeConn),
	}
}

func (h *Hub) Attach(code, memberId string, conn *websocket.Conn) *SafeConn {
	sc, prev := h.AttachDeferredClose(code, memberId, conn)
	// Close the previous connection outside the hub lock so it doesn't stall
	// other parties.
	if prev != nil && prev != sc {
		_ = prev.Close()
	}
	return sc
}

// AttachDeferredClose replaces a member's socket and returns the previous
// connection without closing it. Callers that must coordinate membership and
// socket registration can hold the party lock during this method, then close
// the previous socket after releasing that lock.
func (h *Hub) AttachDeferredClose(code, memberId string, conn *websocket.Conn) (*SafeConn, *SafeConn) {
	return h.attachDeferredClose(code, memberId, NewSafeConn(conn))
}

// AttachHandshakeDeferredClose is the WebSocket-handshake variant: concurrent
// broadcasts wait on the new SafeConn until WriteHandshakeJSON has sent welcome.
func (h *Hub) AttachHandshakeDeferredClose(code, memberId string, conn *websocket.Conn) (*SafeConn, *SafeConn) {
	return h.attachDeferredClose(code, memberId, NewHandshakeSafeConn(conn))
}

func (h *Hub) attachDeferredClose(code, memberId string, sc *SafeConn) (*SafeConn, *SafeConn) {
	h.mu.Lock()
	room, ok := h.sockets[code]
	if !ok {
		room = make(map[string]*SafeConn)
		h.sockets[code] = room
	}
	prev := room[memberId]
	room[memberId] = sc
	h.mu.Unlock()
	return sc, prev
}

// Detach removes sc only when it is still the member's current socket.
// A replaced connection must not detach or mark offline its replacement.
func (h *Hub) Detach(code, memberId string, sc *SafeConn) bool {
	h.mu.Lock()
	defer h.mu.Unlock()

	room, ok := h.sockets[code]
	if !ok || room[memberId] != sc {
		return false
	}
	delete(room, memberId)
	if len(room) == 0 {
		delete(h.sockets, code)
	}
	return true
}

// IsCurrent reports whether sc is still the socket registered for this member.
// Callers coordinating party state should acquire the party lock first, matching
// the lock order used by WebSocket attach and detach.
func (h *Hub) IsCurrent(code, memberId string, sc *SafeConn) bool {
	h.mu.RLock()
	defer h.mu.RUnlock()

	room := h.sockets[code]
	return room != nil && room[memberId] == sc
}

func (h *Hub) DropParty(code string) {
	h.mu.Lock()
	room := h.sockets[code]
	delete(h.sockets, code)
	h.mu.Unlock()

	closeConnections(room)
}

// CloseAll atomically removes every registered socket, then closes connections
// without holding the hub lock. This is used during graceful process shutdown.
func (h *Hub) CloseAll() {
	h.mu.Lock()
	rooms := h.sockets
	h.sockets = make(map[string]map[string]*SafeConn)
	h.mu.Unlock()

	for _, room := range rooms {
		closeConnections(room)
	}
}

func closeConnections(room map[string]*SafeConn) {
	for _, sc := range room {
		_ = sc.Close()
	}
}

func (h *Hub) MembersOnline(code string) []string {
	h.mu.RLock()
	defer h.mu.RUnlock()

	room := h.sockets[code]
	if room == nil {
		return nil
	}
	members := make([]string, 0, len(room))
	for mid := range room {
		members = append(members, mid)
	}
	return members
}

func (h *Hub) ActiveCodes() []string {
	h.mu.RLock()
	defer h.mu.RUnlock()

	codes := make([]string, 0, len(h.sockets))
	for c := range h.sockets {
		codes = append(codes, c)
	}
	return codes
}

func (h *Hub) Send(code, memberId string, payload interface{}) {
	h.mu.RLock()
	room := h.sockets[code]
	var target *SafeConn
	if room != nil {
		target = room[memberId]
	}
	h.mu.RUnlock()

	if target != nil {
		_ = target.WriteJSON(payload)
	}
}

func (h *Hub) CloseMember(code, memberId string) {
	h.mu.RLock()
	room := h.sockets[code]
	var target *SafeConn
	if room != nil { target = room[memberId] }
	h.mu.RUnlock()
	if target != nil { _ = target.Close() }
}

func (h *Hub) Broadcast(code string, payload interface{}, skipMemberId string) {
	h.mu.RLock()
	room := h.sockets[code]
	if room == nil || len(room) == 0 {
		h.mu.RUnlock()
		return
	}
	targets := make([]*SafeConn, 0, len(room))
	for mid, sc := range room {
		if mid != skipMemberId {
			targets = append(targets, sc)
		}
	}
	h.mu.RUnlock()

	// Concurrently write to all targets so one slow mobile network does not delay others
	var wg sync.WaitGroup
	for _, sc := range targets {
		wg.Add(1)
		go func(conn *SafeConn) {
			defer wg.Done()
			_ = conn.WriteJSON(payload)
		}(sc)
	}
	wg.Wait()
}
