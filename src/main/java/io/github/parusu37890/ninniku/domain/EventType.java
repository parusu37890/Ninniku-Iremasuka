package io.github.parusu37890.ninniku.domain;

/** 出来事の種類（詳細設計 3.6）。 */
public enum EventType {
	/** 客が座った。 */
	CUSTOMER_ARRIVED,
	/** 満席で入店しなかった。 */
	CUSTOMER_TURNED_AWAY,
	/** 期限を過ぎて客が帰った（1アウト）。 */
	DEADLINE_OUT,
	/** ゆで上がった。 */
	NOODLE_BOILED,
	/** 伸びの減点（1秒に1件）。 */
	NOODLE_SOGGY_PENALTY,
	/** ざるの麺を捨てた。 */
	NOODLE_DISCARDED,
	/** 正しく提供した。 */
	SERVE_CORRECT,
	/** 誤提供した。 */
	SERVE_WRONG,
	/** 3アウトで終わった。 */
	GAME_OVER
}
