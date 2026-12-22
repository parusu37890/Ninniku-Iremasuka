package io.github.parusu37890.ninniku.domain;

/** ざるの麺を捨てた理由（詳細設計 3.6）。 */
public enum DiscardReason {
	/** プレイヤーがゴミ箱へ捨てた。 */
	MANUAL,
	/** ゆで上がりから決まった時間がたって、自動で捨てた。 */
	AUTO
}
