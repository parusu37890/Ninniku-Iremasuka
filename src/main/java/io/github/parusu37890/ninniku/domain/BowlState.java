package io.github.parusu37890.ninniku.domain;

/** 作業台の丼の状態（詳細設計 3.5）。 */
public enum BowlState {
	/** 空の丼（麺が入っていない）。 */
	EMPTY,
	/** 麺が入っているが、まだ客を選んでいない。客を選ぶまで具材も提供もできない（NIN-64）。 */
	UNASSIGNED,
	/** 麺が入っていて、客にひも付いている。 */
	ASSIGNED,
	/** 麺が入っているが、ひも付いた客がいない（「退店」）。 */
	ABANDONED
}
