package io.github.parusu37890.ninniku.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.entry;

import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/** 具材を入れる・直す・外す（詳細設計 3.5・4.2・5.2・5.4、受け入れ条件 7）。 */
class PutIngredientTest {

	private static final int INTERVAL = 30_000;

	/** 丼1に c1 の麺が入った営業（時刻20000）。丼2は空。 */
	private Game gameWithPlatedBowl() {
		Game game = new Game(TestRules.defaults(), ScriptedCustomerSource.every(INTERVAL));
		game.advance(3_000);
		game.boil(1);
		game.advance(20_000);
		game.plate(1, 1, "c1");
		return game;
	}

	private static void assertViolation(Runnable action, RuleViolation.Code code) {
		assertThatThrownBy(action::run)
				.isInstanceOfSatisfying(RuleViolation.class, violation -> assertThat(violation.code()).isEqualTo(code));
	}

	@Nested
	@DisplayName("入れる・直す・外す")
	class Success {

		@Test
		@DisplayName("麺が入った丼に具材を入れると、丼の中身に入る")
		void puts() {
			Game game = gameWithPlatedBowl();

			game.putIngredient(1, Ingredient.ABURA, Amount.SUKUNAME);

			assertThat(game.bowl(1).ingredients()).containsExactly(entry(Ingredient.ABURA, Amount.SUKUNAME));
		}

		@Test
		@DisplayName("トッピングは ARI で入れられる")
		void putsTopping() {
			Game game = gameWithPlatedBowl();

			game.putIngredient(1, Ingredient.CHEESE, Amount.ARI);

			assertThat(game.bowl(1).ingredients()).containsEntry(Ingredient.CHEESE, Amount.ARI);
		}

		@Test
		@DisplayName("同じ具材を別の量で入れ直すと上書きされる")
		void overwrites() {
			Game game = gameWithPlatedBowl();
			game.putIngredient(1, Ingredient.YASAI, Amount.MASHI);

			game.putIngredient(1, Ingredient.YASAI, Amount.SUKUNAME);

			assertThat(game.bowl(1).ingredients()).containsExactly(entry(Ingredient.YASAI, Amount.SUKUNAME));
		}

		@Test
		@DisplayName("NASHI を送ると、その具材を取り除く")
		void removes() {
			Game game = gameWithPlatedBowl();
			game.putIngredient(1, Ingredient.UZURA, Amount.ARI);
			game.putIngredient(1, Ingredient.YASAI, Amount.FUTSU);

			game.putIngredient(1, Ingredient.UZURA, Amount.NASHI);

			assertThat(game.bowl(1).ingredients()).containsExactly(entry(Ingredient.YASAI, Amount.FUTSU));
		}

		@Test
		@DisplayName("入っていない具材に NASHI を送っても、何も変わらず成功する")
		void removeAbsentIsNoop() {
			Game game = gameWithPlatedBowl();
			game.putIngredient(1, Ingredient.YASAI, Amount.FUTSU);

			game.putIngredient(1, Ingredient.KARAME, Amount.NASHI);

			assertThat(game.bowl(1).ingredients()).containsExactly(entry(Ingredient.YASAI, Amount.FUTSU));
		}

		@Test
		@DisplayName("中身は具材の宣言順に並ぶ")
		void keepsOrder() {
			Game game = gameWithPlatedBowl();
			game.putIngredient(1, Ingredient.UZURA, Amount.ARI);
			game.putIngredient(1, Ingredient.YASAI, Amount.MASHI);

			assertThat(game.bowl(1).ingredients().keySet()).containsExactly(Ingredient.YASAI, Ingredient.UZURA);
		}

		@Test
		@DisplayName("退店の丼（ABANDONED）にも具材を入れられる")
		void abandonedBowl() {
			Game game = gameWithPlatedBowl();
			game.advance(85_000);
			assertThat(game.bowl(1).state()).isEqualTo(BowlState.ABANDONED);

			game.putIngredient(1, Ingredient.ABURA, Amount.MASHI);

			assertThat(game.bowl(1).ingredients()).containsEntry(Ingredient.ABURA, Amount.MASHI);
		}

		/** コールの全選択肢とトッピング3種（受け入れ条件 7）。 */
		static Stream<Arguments> allChoices() {
			return Stream.concat(
					Stream.of(Ingredient.YASAI, Ingredient.NINNIKU, Ingredient.ABURA)
							.flatMap(ingredient -> Stream
									.of(Amount.SUKUNAME, Amount.FUTSU, Amount.MASHI, Amount.MASHIMASHI)
									.map(amount -> Arguments.of(ingredient, amount))),
					Stream.of(Ingredient.KARAME, Ingredient.TAMANEGI, Ingredient.CHEESE, Ingredient.UZURA)
							.map(ingredient -> Arguments.of(ingredient, Amount.ARI)));
		}

		@ParameterizedTest(name = "{0} {1}")
		@MethodSource("allChoices")
		@DisplayName("コールの全選択肢とトッピング3種を入れられる")
		void putsEveryChoice(Ingredient ingredient, Amount amount) {
			Game game = gameWithPlatedBowl();

			game.putIngredient(1, ingredient, amount);

			assertThat(game.bowl(1).ingredients()).containsExactly(entry(ingredient, amount));
		}
	}

	@Nested
	@DisplayName("断るとき")
	class Rejected {

		@Test
		@DisplayName("麺が入っていない丼に入れると NO_NOODLES")
		void noNoodles() {
			Game game = gameWithPlatedBowl();

			assertViolation(() -> game.putIngredient(2, Ingredient.YASAI, Amount.FUTSU), RuleViolation.Code.NO_NOODLES);
		}

		@Test
		@DisplayName("麺が入っていない丼なら NASHI でも NO_NOODLES")
		void noNoodlesEvenNashi() {
			Game game = gameWithPlatedBowl();

			assertViolation(() -> game.putIngredient(2, Ingredient.YASAI, Amount.NASHI), RuleViolation.Code.NO_NOODLES);
		}

		@Test
		@DisplayName("一時停止中なら NOT_RUNNING")
		void notRunning() {
			Game game = gameWithPlatedBowl();
			game.pause(PauseReason.MANUAL);

			assertViolation(() -> game.putIngredient(1, Ingredient.YASAI, Amount.FUTSU), RuleViolation.Code.NOT_RUNNING);
		}

		@Test
		@DisplayName("具材に合わない量は IllegalArgumentException（API では 400 として先に断る）")
		void wrongAmount() {
			Game game = gameWithPlatedBowl();

			assertThatThrownBy(() -> game.putIngredient(1, Ingredient.CHEESE, Amount.MASHI))
					.isInstanceOf(IllegalArgumentException.class);
		}

		@Test
		@DisplayName("範囲外の丼の番号は IllegalArgumentException")
		void outOfRange() {
			Game game = gameWithPlatedBowl();

			assertThatThrownBy(() -> game.putIngredient(5, Ingredient.YASAI, Amount.FUTSU))
					.isInstanceOf(IllegalArgumentException.class);
		}

		@Test
		@DisplayName("ヤサイ・ニンニク・アブラに ARI は入れられない")
		void callDoesNotAcceptAri() {
			Game game = gameWithPlatedBowl();

			for (Ingredient ingredient : List.of(Ingredient.YASAI, Ingredient.NINNIKU, Ingredient.ABURA)) {
				assertThatThrownBy(() -> game.putIngredient(1, ingredient, Amount.ARI))
						.isInstanceOf(IllegalArgumentException.class);
			}
		}
	}
}
