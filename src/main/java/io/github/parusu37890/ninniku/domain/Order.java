package io.github.parusu37890.ninniku.domain;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;

/**
 * 客の注文。「具材 → 量」の表で、付けないものは入れない（詳細設計 3.1）。
 * 表の順番は Ingredient の宣言順になる。
 */
public record Order(Map<Ingredient, Amount> items) {

	public Order {
		EnumMap<Ingredient, Amount> copy = new EnumMap<>(Ingredient.class);
		items.forEach((ingredient, amount) -> {
			if (!ingredient.accepts(amount)) {
				throw new IllegalArgumentException(ingredient + " に " + amount + " は頼めません");
			}
			copy.put(ingredient, amount);
		});
		for (Ingredient ingredient : Ingredient.values()) {
			if (ingredient.isCall() && !copy.containsKey(ingredient)) {
				throw new IllegalArgumentException("注文に " + ingredient + " がありません");
			}
		}
		items = Collections.unmodifiableMap(copy);
	}
}
