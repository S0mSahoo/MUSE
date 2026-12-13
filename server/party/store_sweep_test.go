package party

import (
	"testing"
	"time"

	"github.com/S0mSahoo/MUSE/server/clock"
	"github.com/S0mSahoo/MUSE/server/config"
)

func waitForStoreLockDuringBlockedSweep(t *testing.T, store *PartyStore, sweepDone <-chan struct{}) bool {
	t.Helper()
	deadline := time.Now().Add(2 * time.Second)
	for time.Now().Before(deadline) {
		if store.mu.TryLock() {
			store.mu.Unlock()
			return true
		}
		select {
		case <-sweepDone:
			return false
		default:
		}
		time.Sleep(time.Millisecond)
	}
	return false
}

func TestSweepDoesNotHoldStoreLockWhileWaitingForPartyLock(t *testing.T) {
	store := NewPartyStore()
	room, err := store.Create()
	if err != nil {
		t.Fatal(err)
	}

	room.Lock()
	done := make(chan struct{})
	go func() {
		store.Sweep(clock.NowMs())
		close(done)
	}()

	// Give the sweeper a chance to take its snapshot and block on this room.
	time.Sleep(10 * time.Millisecond)
	available := waitForStoreLockDuringBlockedSweep(t, store, done)
	room.Unlock()
	select {
	case <-done:
	case <-time.After(2 * time.Second):
		t.Fatal("sweep did not finish after the room lock was released")
	}
	if !available {
		t.Fatal("sweep held the global party-store lock while waiting for a room lock")
	}
}

func TestSweepCannotDeleteReplacementRoomFromStaleSnapshot(t *testing.T) {
	store := NewPartyStore()
	room, err := store.Create()
	if err != nil {
		t.Fatal(err)
	}
	room.CreatedAtMs = clock.NowMs() - config.PartyMaxAgeMs - 1
	room.Lock()

	done := make(chan struct{})
	go func() {
		store.Sweep(clock.NowMs())
		close(done)
	}()

	// Once the store lock is available again, the sweep has copied its room
	// snapshot and is waiting for the old room's lock.
	time.Sleep(10 * time.Millisecond)
	available := waitForStoreLockDuringBlockedSweep(t, store, done)
	if !available {
		room.Unlock()
		<-done
		t.Fatal("sweep kept the store lock while waiting for the expired room")
	}

	replacement := NewPartyWithMaxMembers(room.Code, room.MaxMembers)
	store.mu.Lock()
	store.parties[room.Code] = replacement
	store.mu.Unlock()

	room.Unlock()
	select {
	case <-done:
	case <-time.After(2 * time.Second):
		t.Fatal("sweep did not finish after the expired room was released")
	}

	current, err := store.Get(room.Code)
	if err != nil {
		t.Fatalf("replacement room was removed: %v", err)
	}
	if current != replacement {
		t.Fatal("sweep removed or replaced a newer room with the same code")
	}
}
