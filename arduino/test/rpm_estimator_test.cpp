// Copyright (c) 2025-2026 ryzlab (https://github.com/ryzlab/shiftlight)
// SPDX-License-Identifier: MIT

// Host test for RpmEstimator (runs on a computer, not on the Arduino).
// From the repository root:
//   c++ -std=c++11 -Wall -Iarduino/shiftlight arduino/test/rpm_estimator_test.cpp -o /tmp/rpm_estimator_test && /tmp/rpm_estimator_test
// It lives outside arduino/shiftlight/ because the Arduino IDE compiles every
// .cpp in the sketch folder.
#include "RpmEstimator.h"
#include <cstdio>
#include <cstdlib>
static int fails = 0;
#define CHECK(name, got, want) do { long got_=(got), want_=(want); if (got_!=want_) { printf("FAIL %s: got %ld want %ld\n", name, got_, want_); fails++; } else printf("ok   %s = %ld\n", name, got_); } while(0)
int main() {
  RpmEstimator e;
  CHECK("no readings -> fallback", e.estimate(0, 123), 123);
  e.add(6000, 1000000);
  CHECK("one reading -> as read", e.estimate(1030000, -1), 6000);
  e.add(6200, 1050000);  // +200 in 50 ms = 4 rpm/ms
  CHECK("30 ms after, rising 4/ms", e.estimate(1080000, -1), 6320);
  CHECK("at reading time", e.estimate(1050000, -1), 6200);
  CHECK("capped at 100 ms ahead", e.estimate(1050000 + 400000, -1), 6600);
  // averaging over last 4 readings: noisy middle reading
  RpmEstimator n;
  n.add(5000, 0); n.add(5300, 20000); n.add(5150, 40000); n.add(5300, 60000); // overall +300/60ms = 5/ms
  CHECK("rate averaged over 4 readings", n.estimate(80000, -1), 5400);
  // gear change: drop
  RpmEstimator g;
  g.add(7000, 0); g.add(7100, 50000); g.add(4500, 100000);
  CHECK("after shift, falling estimate clamps >= 0", g.estimate(200000, -1) >= 0, 1);
  CHECK("after shift value", g.estimate(150000, -1), 4500 + (4500-7000)*50000/100000);
  // stale history: readings 1 s apart -> no extrapolation
  RpmEstimator s;
  s.add(3000, 0); s.add(4000, 1000000);
  CHECK("stale history -> latest", s.estimate(1050000, -1), 4000);
  // micros() wrap-around
  RpmEstimator w;
  uint32_t t0 = 0xFFFFFFFFu - 30000u;
  w.add(6000, t0); w.add(6200, t0 + 50000u);  // second reading after wrap
  CHECK("across micros() wrap", w.estimate(t0 + 80000u, -1), 6320);
  // overflow bound: biggest difference, max age
  RpmEstimator o;
  o.add(0, 0); o.add(16383, 30000);   // shortest span with a rate would be 15 ms
  CHECK("clamped at max", o.estimate(30000 + 100000, -1), 16383);
  RpmEstimator d;
  d.add(16383, 0); d.add(0, 30000);
  CHECK("clamped at 0", d.estimate(30000 + 100000, -1), 0);
  // several answers within a few ms (as from several control units) count as one reading
  RpmEstimator b;
  b.add(1312, 0); b.add(1312, 500); b.add(1280, 2900); b.add(1321, 3200);
  CHECK("burst merged -> no rate, latest value", b.estimate(23200, -1), 1321);
  b.add(1312, 21000); b.add(1320, 41000);
  CHECK("after burst: rate from 3200..41000 only", b.estimate(51000, -1), 1320 + (1320-1321)*10000/37800);
  // readings 10 ms apart are too close to give a rate
  RpmEstimator c;
  c.add(1000, 0); c.add(1100, 10000);
  CHECK("span under 15 ms -> latest", c.estimate(20000, -1), 1100);
  // reset
  e.reset();
  CHECK("reset -> fallback", e.estimate(0, 77), 77);
  // ring buffer: more than HISTORY readings uses last 4
  RpmEstimator r;
  r.add(1000, 0); r.add(9000, 10000); r.add(3000, 20000); r.add(3100, 30000); r.add(3200, 40000); r.add(3300, 50000);
  CHECK("ring keeps last 4 (3000..3300 over 30 ms)", r.estimate(60000, -1), 3400);
  printf(fails ? "%d FAILED\n" : "all passed\n", fails);
  return fails != 0;
}
