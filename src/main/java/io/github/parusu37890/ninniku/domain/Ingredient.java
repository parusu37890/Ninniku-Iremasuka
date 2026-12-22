package io.github.parusu37890.ninniku.domain;

import java.util.EnumSet;
import java.util.Set;

/**
 * 具材。宣言の順番が、注文と丼の中身の表の順番になる（詳細設計 3.1）。
 */
public enum Ingredient {
	YASAI(Kind.CALL),
	NINNIKU(Kind.CALL),
	ABURA(Kind.CALL),
	KARAME(Kind.ON_OFF),
	TAMANEGI(Kind.ON_OFF),
	CHEESE(Kind.ON_OFF),
	UZURA(Kind.ON_OFF);

	private enum Kind {
		/** 4段階の量で頼む（ヤサイ・ニンニク・アブラ）。 */
		CALL(EnumSet.of(Amount.SUKUNAME, Amount.FUTSU, Amount.MASHI, Amount.MASHIMASHI)),
		/** 付けるか付けないか（カラメ・トッピング）。 */
		ON_OFF(EnumSet.of(Amount.ARI));

		private final Set<Amount> amounts;

		Kind(Set<Amount> amounts) {
			this.amounts = amounts;
		}
	}

	private final Kind kind;

	Ingredient(Kind kind) {
		this.kind = kind;
	}

	/** 注文や丼の中身の表に入れられる量か。NASHI はどの具材でも入れられない。 */
	public boolean accepts(Amount amount) {
		return kind.amounts.contains(amount);
	}

	/** 4段階の量で頼む具材か（ヤサイ・ニンニク・アブラ）。 */
	public boolean isCall() {
		return kind == Kind.CALL;
	}
}
