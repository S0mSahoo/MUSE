package presence

import (
	"sync"
	"testing"
	"time"
)

func TestTrackerConcurrentPingsAndSweeps(t *testing.T) {
	const installs = 16
	tracker := NewTracker(time.Minute, 0)

	var workers sync.WaitGroup
	start := make(chan struct{})
	for i := 0; i < installs; i++ {
		id := [16]byte{15: byte(i + 1)}
		workers.Add(1)
		go func() {
			defer workers.Done()
			<-start
			for n := 0; n < 200; n++ {
				tracker.Ping(id, Android, int64(n))
			}
		}()
	}

	sweeperDone := make(chan struct{})
	go func() {
		defer close(sweeperDone)
		<-start
		for n := 0; n < 200; n++ {
			tracker.Sweep(int64(n))
			_ = tracker.Counts()
		}
	}()

	close(start)
	workers.Wait()
	<-sweeperDone

	tracker.Sweep(200)
	if got := tracker.Counts(); got.Online != installs || got.Android != installs {
		t.Fatalf("after concurrent updates got %+v, want %d online Android installs", got, installs)
	}
}
