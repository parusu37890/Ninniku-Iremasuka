package io.github.parusu37890.ninniku.domain;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;

/**
 * 作業台の丼（詳細設計 3.5）。
 * 麺を入れる・具材を入れる・提供する操作は、ストーリー（NIN-42〜44）で足す。今は空の丼だけを持つ。
 */
public final class Bowl {

	private final int no;
	private BowlState state = BowlState.EMPTY;
	private String noodleId;
	private String customerId;
	/** 入れた具材。注文と同じ「具材 → 量」の表。 */
	private final Map<Ingredient, Amount> ingredients = new EnumMap<>(Ingredient.class);

	Bowl(int no) {
		this.no = no;
	}

	public int no() {
		return no;
	}

	public BowlState state() {
		return state;
	}

	/** 麺が入っていなければ null。 */
	public String noodleId() {
		return noodleId;
	}

	/** 客にひも付いていなければ null。 */
	public String customerId() {
		return customerId;
	}

	public Map<Ingredient, Amount> ingredients() {
		return Collections.unmodifiableMap(new EnumMap<>(ingredients));
	}
}
