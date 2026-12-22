package io.github.parusu37890.ninniku.domain;

/** 時計の種類（基本設計 3.2）。 */
public enum ClockType {
	/** 実際の経過時間で進む。試遊に使う。 */
	REAL,
	/** 「時間を進める」API を呼んだぶんだけ進む。自動テストと curl での確認に使う。 */
	MANUAL
}
