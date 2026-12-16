package clock

import (
	"testing"
	"time"
)

func TestNowMsIsNonDecreasing(t *testing.T) {
	previous := NowMs()
	for i := 0; i < 1_000; i++ {
		current := NowMs()
		if current < previous {
			t.Fatalf("NowMs moved backwards: previous=%d current=%d", previous, current)
		}
		previous = current
	}
}

func TestNowMsTracksUnixWallTime(t *testing.T) {
	before := time.Now().UnixMilli()
	got := NowMs()
	after := time.Now().UnixMilli()

	// The clock is anchored to wall time at process startup and advances from
	// a monotonic source. Allow a small scheduling/initialization margin while
	// catching epoch-unit or origin mistakes.
	const toleranceMs = int64(5_000)
	if got < before-toleranceMs || got > after+toleranceMs {
		t.Fatalf("NowMs()=%d is outside wall-clock range [%d, %d] with %dms tolerance",
			got, before, after, toleranceMs)
	}
}
