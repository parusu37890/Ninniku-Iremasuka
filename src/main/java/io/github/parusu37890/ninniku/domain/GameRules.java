package io.github.parusu37890.ninniku.domain;

/**
 * ゲームのルールが使う調整値（詳細設計 11章）。時間はミリ秒の整数で持つ。
 */
public record GameRules(
		int baseScore,
		int soggyPenaltyPerSecond,
		int soggyPenaltyMax,
		int wrongServePenalty,
		int boilMs,
		int soggyGraceMs,
		int autoDiscardMs,
		int deadlineStartMs,
		int deadlineMinMs,
		int leaveAfterOverdueMs,
		int arrivalIntervalStartMs,
		int arrivalIntervalMinMs,
		double arrivalJitterMin,
		double arrivalJitterMax,
		int rampUpMs,
		int workbenchSlots,
		int disconnectTimeoutMs) {

	/** 1刻みの長さ（詳細設計 6.1）。 */
	public static final int TICK_MS = 100;

	public GameRules {
		requireTicks("boilMs", boilMs);
		requireTicks("soggyGraceMs", soggyGraceMs);
		requireTicks("autoDiscardMs", autoDiscardMs);
		requireTicks("deadlineStartMs", deadlineStartMs);
		requireTicks("deadlineMinMs", deadlineMinMs);
		requireTicks("leaveAfterOverdueMs", leaveAfterOverdueMs);
		requireTicks("arrivalIntervalStartMs", arrivalIntervalStartMs);
		requireTicks("arrivalIntervalMinMs", arrivalIntervalMinMs);
		requireTicks("rampUpMs", rampUpMs);
		requireTicks("disconnectTimeoutMs", disconnectTimeoutMs);
	}

	/** 時刻はすべて100ミリ秒単位で扱う（詳細設計 6.2）。そうでない値は受け付けない。 */
	private static void requireTicks(String name, int ms) {
		if (ms % TICK_MS != 0) {
			throw new IllegalArgumentException(name + " は " + TICK_MS + " ミリ秒単位にしてください: " + ms);
		}
	}
}
