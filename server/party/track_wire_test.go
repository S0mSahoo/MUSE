package party

import (
	"math"
	"strings"
	"testing"
)

func TestTrackFromWireRejectsMissingOrInvalidVideoID(t *testing.T) {
	for name, raw := range map[string]map[string]interface{}{
		"nil payload": nil,
		"missing ID":  {"title": "Track"},
		"empty ID":    {"videoId": ""},
		"wrong type":  {"videoId": 42},
	} {
		t.Run(name, func(t *testing.T) {
			if got := TrackFromWire(raw); got != nil {
				t.Fatalf("TrackFromWire(%v) = %+v, want nil", raw, got)
			}
		})
	}
}

func TestTrackFromWireBoundsTextFields(t *testing.T) {
	raw := map[string]interface{}{
		"videoId":      strings.Repeat("v", 140),
		"title":        strings.Repeat("t", 320),
		"artist":       strings.Repeat("a", 320),
		"thumbnailUrl": strings.Repeat("u", 1_020),
	}
	got := TrackFromWire(raw)
	if got == nil {
		t.Fatal("TrackFromWire returned nil for a valid video ID")
	}
	if len(got.VideoId) != 128 || len(got.Title) != 300 || len(got.Artist) != 300 {
		t.Fatalf("text field bounds not applied: videoId=%d title=%d artist=%d",
			len(got.VideoId), len(got.Title), len(got.Artist))
	}
	if got.ThumbnailUrl == nil || len(*got.ThumbnailUrl) != 1_000 {
		t.Fatalf("thumbnail URL bound not applied: %+v", got.ThumbnailUrl)
	}
}

func TestTrackFromWireAcceptsOnlyFinitePositiveDurations(t *testing.T) {
	for name, duration := range map[string]float64{
		"zero":       0,
		"negative":   -1,
		"nan":        math.NaN(),
		"positive infinity": math.Inf(1),
		"negative infinity": math.Inf(-1),
		"int64 overflow":    math.Ldexp(1, 63),
	} {
		t.Run(name, func(t *testing.T) {
			got := TrackFromWire(map[string]interface{}{"videoId": "track", "durationMs": duration})
			if got == nil {
				t.Fatal("TrackFromWire returned nil")
			}
			if got.DurationMs != nil {
				t.Fatalf("invalid duration %v was retained as %d", duration, *got.DurationMs)
			}
		})
	}
}

func TestTrackFromWirePreservesValidDurationAndAutoplay(t *testing.T) {
	got := TrackFromWire(map[string]interface{}{
		"videoId":      "track",
		"durationMs":   float64(123_456),
		"fromAutoplay": true,
	})
	if got == nil || got.DurationMs == nil || *got.DurationMs != 123_456 || !got.FromAutoplay {
		t.Fatalf("valid wire fields were not preserved: %+v", got)
	}
}
