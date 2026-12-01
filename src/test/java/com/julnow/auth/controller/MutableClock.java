package com.julnow.auth.controller;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;

// Test clock that can be moved forward.
// Microseconds only, like Postgres, so a saved time reads back exactly the same
class MutableClock extends Clock {

    private Instant now = start();

    void plus(Duration duration) {
        now = now.plus(duration);
    }

    void reset() {
        now = start();
    }

    private static Instant start() {
        return Instant.now().truncatedTo(ChronoUnit.MICROS);
    }

    @Override
    public Instant instant() {
        return now;
    }

    @Override
    public ZoneId getZone() {
        return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(ZoneId zone) {
        return this;
    }
}
