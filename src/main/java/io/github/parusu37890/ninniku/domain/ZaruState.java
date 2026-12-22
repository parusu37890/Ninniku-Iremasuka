package io.github.parusu37890.ninniku.domain;

/** ざるの状態（詳細設計 3.4）。 */
public enum ZaruState {
	/** 空。 */
	EMPTY,
	/** ゆで中。 */
	BOILING,
	/** ゆで上がり（減点しない猶予のうち）。 */
	READY,
	/** 伸び中（猶予を過ぎた）。 */
	SOGGY
}
