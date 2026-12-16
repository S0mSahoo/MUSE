package codes

import (
	"strings"
	"testing"
	"errors"
)

func TestNormalise(t *testing.T) {
	cases := []struct {
		in   string
		want string
	}{
		{"abc123", "ABC123"},
		{"abc-def", "ABCDEF"},
		{" 123 456 ", "123456"},
		{"o 1 l i", "0111"},
		{"OIL", "011"},
		{"a/b.c", "ABC"},
		{"", ""},
	}
	for _, c := range cases {
		if got := Normalise(c.in); got != c.want {
			t.Errorf("Normalise(%q) = %q, want %q", c.in, got, c.want)
		}
	}
}

func TestIsValid(t *testing.T) {
	if !IsValid("ABCDEF") {
		t.Errorf("IsValid(ABCDEF) = false, want true")
	}
	for _, bad := range []string{"", "ABCDE", "ABCDEFG", "ABCDEI", "ABCDEL", "ABCDEO", "abcDEF", "ABC EF"} {
		if IsValid(bad) {
			t.Errorf("IsValid(%q) = true, want false", bad)
		}
	}
}

func TestNewCode(t *testing.T) {
	seen := make(map[string]bool)
	for i := 0; i < 100; i++ {
		code, err := NewCode()
		if err != nil { t.Fatalf("NewCode() error: %v", err) }
		if !IsValid(code) {
			t.Fatalf("NewCode() = %q, which IsValid rejects", code)
		}
		seen[code] = true
	}
	if len(seen) < 90 {
		t.Errorf("NewCode() produced only %d unique codes in 100 tries, want near 100", len(seen))
	}
	for _, r := range "ILOilo " {
		if strings.ContainsRune(Alphabet, r) {
			t.Errorf("Alphabet contains %q, which Normalise maps away", r)
		}
	}
}

func TestNewCodeFailsClosedWhenEntropyFails(t *testing.T) {
	_, err := newCode(failingReader{})
	if err == nil { t.Fatal("newCode() succeeded without secure entropy") }
}

type failingReader struct{}
func (failingReader) Read([]byte) (int, error) { return 0, errors.New("entropy unavailable") }
