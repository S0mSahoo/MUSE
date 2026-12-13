#include "loopmix/loop_mix_renderer.h"

#include <cassert>
#include <cmath>
#include <cstdint>
#include <vector>

int main() {
  muse::loopmix::Deck deck;
  deck.left.resize(512);
  deck.right.resize(512);
  deck.loopStart = 100;
  deck.loopEnd = 200;
  deck.releaseAt = 250.75;

  // The final integer sample before the fractional release still loops.
  assert(deck.sampleAt(249) == 149);
  assert(deck.sampleAt(250) == 150);

  // The first sample after release maps to loopEnd, not loopEnd + 1.
  // Subsequent samples advance linearly without a one-sample phase jump.
  assert(deck.sampleAt(251) == 200);
  assert(deck.sampleAt(252) == 201);

  const double sampleRate = 48000.0;
  const double expected = deck.regionStart + (200.25 / sampleRate);
  assert(std::abs(deck.trackSecondsAt(251, sampleRate) - expected) < 1e-12);

  // An integral release boundary retains the exact expected mapping too.
  deck.releaseAt = 250.0;
  assert(deck.sampleAt(249) == 149);
  assert(deck.sampleAt(250) == 200);
  assert(deck.sampleAt(251) == 201);
  return 0;
}
