package io.github.parusu37890.ninniku.domain;

import java.time.Instant;
import java.util.Objects;

/**
 * 1つの営業をまとめて持つ入れ物。営業の ID、シード、ゲーム（Game）、時間の進め方（TimeKeeper）と、
 * 最後に使われた時刻（10分使われていない営業を片付けるのに使う。基本設計 2.3）を持つ。
 * スレッドセーフではない。GameService がこのオブジェクトで synchronized してから触る。
 */
public final class GameSession {

	private final String id;
	private final long seed;
	private final Game game;
	private final TimeKeeper timeKeeper;
	private volatile Instant lastAccessedAt;

	public GameSession(String id, long seed, Game game, TimeKeeper timeKeeper, Instant createdAt) {
		this.id = Objects.requireNonNull(id);
		this.seed = seed;
		this.game = Objects.requireNonNull(game);
		this.timeKeeper = Objects.requireNonNull(timeKeeper);
		this.lastAccessedAt = Objects.requireNonNull(createdAt);
	}

	/** 営業が使われたことを記録する。 */
	public void touch(Instant now) {
		lastAccessedAt = now;
	}

	public String id() {
		return id;
	}

	public long seed() {
		return seed;
	}

	public Game game() {
		return game;
	}

	public TimeKeeper timeKeeper() {
		return timeKeeper;
	}

	public ClockType clockType() {
		return timeKeeper.clockType();
	}

	public Instant lastAccessedAt() {
		return lastAccessedAt;
	}
}
