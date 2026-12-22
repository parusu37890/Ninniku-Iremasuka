package io.github.parusu37890.ninniku.domain;

/** 席にいる客の状態（詳細設計 3.3）。 */
public enum CustomerState {
	/** 提供期限まで待っている。 */
	WAITING,
	/** 提供期限を過ぎた。 */
	OVERDUE
}
