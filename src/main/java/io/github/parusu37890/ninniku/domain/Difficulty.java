package io.github.parusu37890.ninniku.domain;

/**
 * 時間とともに難しくする計算（詳細設計 7章）。
 * 値は「始めの値 −（始めの値 − 最後の値）× min(t ÷ 難しさが最大になるまでの時間, 1)」で直線的に縮む。
 */
public final class Difficulty {

	/** 小数の誤差（13999.999… など）で1刻みぶん切り捨てすぎないための余裕。 */
	private static final double EPSILON = 1e-9;

	private Difficulty() {
	}

	/** 時刻 t に座った客の提供期限。乱数は使わない。100ミリ秒単位に切り捨てる。 */
	public static int deadlineMs(GameRules rules, long gameTimeMs) {
		int start = rules.deadlineStartMs();
		int end = rules.deadlineMinMs();
		long t = Math.min(gameTimeMs, rules.rampUpMs());
		// 小数を使わずに計算する。縮む量を切り上げると、結果は切り捨てになる。
		long shrinkMs = Math.ceilDiv((long) (start - end) * t, rules.rampUpMs());
		return floorToTick(start - shrinkMs);
	}

	/** 時刻 t の来店の基準の間隔（ばらつきを掛ける前）。 */
	public static double baseArrivalIntervalMs(GameRules rules, long gameTimeMs) {
		int start = rules.arrivalIntervalStartMs();
		int end = rules.arrivalIntervalMinMs();
		double progress = Math.min((double) gameTimeMs / rules.rampUpMs(), 1.0);
		return start - (start - end) * progress;
	}

	/** 100ミリ秒単位に切り捨てる。 */
	public static int floorToTick(double ms) {
		return (int) Math.floor(ms / GameRules.TICK_MS + EPSILON) * GameRules.TICK_MS;
	}
}
