package io.github.parusu37890.ninniku.domain;

import java.time.Clock;

/**
 * 営業ごとに、時計からゲーム内の時間を進める（基本設計 3.1・3.2、詳細設計 6.3）。
 * 時計は java.time.Clock を差し込むので、テストでは好きな時刻を作れる。
 * Game は時計を持たないので、「何ミリ秒たったか」をここで計算して Game に渡す。
 * GameService は、営業が見つかったリクエスト（詳細設計 5.2 の手順3まで通ったもの）ごとに catchUp を呼ぶ。
 */
public final class TimeKeeper {

	private final ClockType clockType;
	private final Clock clock;
	private final int disconnectTimeoutMs;
	/** 最後に時間を進めた実時刻（エポックからのミリ秒）。 */
	private long lastCaughtUpAtMs;

	public TimeKeeper(ClockType clockType, Clock clock, GameRules rules) {
		this.clockType = clockType;
		this.clock = clock;
		this.disconnectTimeoutMs = rules.disconnectTimeoutMs();
		this.lastCaughtUpAtMs = clock.millis();
	}

	/**
	 * 前回から今までの実時間ぶん、ゲームの時間を進める。手動の時計の営業では何もしない。
	 * カウントダウン中か営業中に、前回から決まった時間（2秒）以上あいていたら、
	 * 時間を進めずに DISCONNECTED で一時停止する（繰り越していた端数も捨てる）。
	 */
	public void catchUp(Game game) {
		if (clockType == ClockType.MANUAL) {
			return;
		}
		long now = clock.millis();
		long elapsed = Math.max(0, now - lastCaughtUpAtMs);
		lastCaughtUpAtMs = now;

		boolean ticking = game.phase() == Phase.COUNTDOWN || game.phase() == Phase.RUNNING;
		if (!ticking) {
			return;
		}
		if (elapsed >= disconnectTimeoutMs) {
			game.pause(PauseReason.DISCONNECTED);
			return;
		}
		game.advance(elapsed);
	}

	/**
	 * 「時間を進める」API（手動の時計の営業だけ）。
	 *
	 * @throws RuleViolation 実時間の営業なら CLOCK_NOT_MANUAL（段階にかかわらず。詳細設計 5.2）
	 */
	public void advanceManually(Game game, long ms) {
		if (clockType != ClockType.MANUAL) {
			throw new RuleViolation(RuleViolation.Code.CLOCK_NOT_MANUAL);
		}
		game.advance(ms);
	}

	public ClockType clockType() {
		return clockType;
	}
}
