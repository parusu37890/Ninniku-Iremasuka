package io.github.parusu37890.ninniku.domain;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;

/**
 * 作業台の丼（詳細設計 3.5）。状態は Game が書き換える。
 * 提供した丼と捨てた丼は、その場で新しい空の丼に替わる（reset）。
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

	/** 麺を入れる。客を選んでいなければ（customerId が null）客なしの丼になる。 */
	void plate(String noodleId, String customerId) {
		this.state = customerId == null ? BowlState.UNASSIGNED : BowlState.ASSIGNED;
		this.noodleId = noodleId;
		this.customerId = customerId;
	}

	/** 客なしの丼を客にひも付ける。 */
	void assign(String customerId) {
		this.state = BowlState.ASSIGNED;
		this.customerId = customerId;
	}

	/** ひも付いた客がいなくなった（「退店」）。麺と具材は残る。 */
	void abandon() {
		this.state = BowlState.ABANDONED;
		this.customerId = null;
	}

	/** 具材を入れる・直す。NASHI なら取り除く（入っていなければ何もしない）。 */
	void put(Ingredient ingredient, Amount amount) {
		if (amount == Amount.NASHI) {
			ingredients.remove(ingredient);
		} else {
			ingredients.put(ingredient, amount);
		}
	}

	/** 新しい空の丼に替える。 */
	void reset() {
		this.state = BowlState.EMPTY;
		this.noodleId = null;
		this.customerId = null;
		this.ingredients.clear();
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
