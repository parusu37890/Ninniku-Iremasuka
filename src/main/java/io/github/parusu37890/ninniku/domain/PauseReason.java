package io.github.parusu37890.ninniku.domain;

/** 一時停止の理由（基本設計 3.4）。 */
public enum PauseReason {
	/** プレイヤーが一時停止ボタンを押した。 */
	MANUAL,
	/** 画面が隠れた（アプリの切り替え、スリープ）。 */
	HIDDEN,
	/** 実時間の営業で、問い合わせが届かなくなった（詳細設計 6.3）。 */
	DISCONNECTED
}
