package io.github.parusu37890.ninniku.domain;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

/** テスト用の時計。tick で好きなだけ進める。 */
public final class MutableClock extends Clock {

	private Instant now = Instant.parse("2026-12-22T12:00:00Z");

	public void tick(long ms) {
		now = now.plusMillis(ms);
	}

	@Override
	public ZoneId getZone() {
		return ZoneOffset.UTC;
	}

	@Override
	public Clock withZone(ZoneId zone) {
		return this;
	}

	@Override
	public Instant instant() {
		return now;
	}
}
