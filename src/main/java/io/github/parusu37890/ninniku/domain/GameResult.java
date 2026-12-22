package io.github.parusu37890.ninniku.domain;

/**
 * 営業が終わったときの結果（詳細設計 3.7）。
 * baseTotal に失点の points を足すと score になる（受け入れ条件 12）。
 *
 * @param baseTotal    基本点の合計
 * @param noodleSoggy  麺の伸び。count は減点された麺の杯数
 * @param serveWrong   誤提供。count は回数
 * @param deadlineOuts 提供期限切れのアウトの回数
 */
public record GameResult(int baseTotal, Penalty noodleSoggy, Penalty serveWrong, int deadlineOuts) {

	/** 失点の内訳。points は負の数（減点がなければ0）。 */
	public record Penalty(int count, int points) {
	}
}
