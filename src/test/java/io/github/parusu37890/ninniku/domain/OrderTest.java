package io.github.parusu37890.ninniku.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 注文の表（詳細設計 3.1）。 */
class OrderTest {

	@Test
	@DisplayName("表の順番は、ヤサイ・ニンニク・アブラ・カラメ・玉ねぎ・チーズ・うずら")
	void keepsIngredientOrder() {
		Order order = new Order(Map.of(
				Ingredient.UZURA, Amount.ARI,
				Ingredient.ABURA, Amount.FUTSU,
				Ingredient.KARAME, Amount.ARI,
				Ingredient.YASAI, Amount.MASHI,
				Ingredient.NINNIKU, Amount.SUKUNAME));

		assertThat(order.items().keySet()).containsExactly(
				Ingredient.YASAI, Ingredient.NINNIKU, Ingredient.ABURA, Ingredient.KARAME, Ingredient.UZURA);
	}

	@Test
	@DisplayName("カラメやトッピングに ARI 以外の量は頼めない")
	void rejectsAmountThatDoesNotFit() {
		assertThatThrownBy(() -> new Order(Map.of(
				Ingredient.YASAI, Amount.FUTSU,
				Ingredient.NINNIKU, Amount.FUTSU,
				Ingredient.ABURA, Amount.FUTSU,
				Ingredient.KARAME, Amount.MASHI)))
				.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	@DisplayName("ヤサイ・ニンニク・アブラに ARI や NASHI は頼めない")
	void rejectsOnOffAmountForCall() {
		assertThatThrownBy(() -> new Order(Map.of(
				Ingredient.YASAI, Amount.NASHI,
				Ingredient.NINNIKU, Amount.FUTSU,
				Ingredient.ABURA, Amount.FUTSU)))
				.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	@DisplayName("ヤサイ・ニンニク・アブラは、必ず注文に入る")
	void requiresCallIngredients() {
		assertThatThrownBy(() -> new Order(Map.of(
				Ingredient.YASAI, Amount.FUTSU,
				Ingredient.NINNIKU, Amount.FUTSU)))
				.isInstanceOf(IllegalArgumentException.class);
	}
}
