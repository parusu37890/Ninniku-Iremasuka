package io.github.parusu37890.ninniku.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.entry;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/** 麺を丼に入れる（詳細設計 3.5・4.2・5.2、受け入れ条件 6・17）。 */
class PlateTest {

	/** 2人目の客が来るのは時刻 30000（席2）。c1 は席1で、時刻105000で帰る。 */
	private static final int INTERVAL = 30_000;

	/** ざる1の麺がゆで上がった直後（時刻20000）の営業。席1に c1 がいる。 */
	private Game gameWithReadyNoodle() {
		Game game = new Game(TestRules.defaults(), ScriptedCustomerSource.every(INTERVAL));
		game.advance(3_000);
		game.boil(1);
		game.advance(20_000);
		return game;
	}

	private static void assertViolation(Runnable action, RuleViolation.Code code) {
		assertThatThrownBy(action::run)
				.isInstanceOfSatisfying(RuleViolation.class, violation -> assertThat(violation.code()).isEqualTo(code));
	}

	@Nested
	@DisplayName("入れられるとき")
	class Success {

		@Test
		@DisplayName("取れる麺を空の丼に入れると、丼は客にひも付く（ASSIGNED）")
		void assignsBowl() {
			Game game = gameWithReadyNoodle();

			game.plate(1, 2, "c1");

			Bowl bowl = game.bowls().get(1);
			assertThat(bowl.state()).isEqualTo(BowlState.ASSIGNED);
			assertThat(bowl.customerId()).isEqualTo("c1");
		}

		@Test
		@DisplayName("麺の ID が丼に移り、ざるは空になる")
		void movesNoodle() {
			Game game = gameWithReadyNoodle();

			game.plate(1, 2, "c1");

			assertThat(game.bowls().get(1).noodleId()).isEqualTo("n1");
			assertThat(game.zaru(1).state()).isEqualTo(ZaruState.EMPTY);
		}

		@Test
		@DisplayName("麺を入れた丼の具材は、まだ空")
		void noIngredientsYet() {
			Game game = gameWithReadyNoodle();

			game.plate(1, 1, "c1");

			assertThat(game.bowls().getFirst().ingredients()).isEmpty();
		}

		@Test
		@DisplayName("伸び中の麺も入れられる")
		void soggyNoodle() {
			Game game = gameWithReadyNoodle();
			game.advance(15_100);

			game.plate(1, 1, "c1");

			assertThat(game.bowls().getFirst().noodleId()).isEqualTo("n1");
		}

		@Test
		@DisplayName("入れた時点で伸びの減点は止まり、それまでの減点は残る")
		void stopsSoggyPenalty() {
			Game game = gameWithReadyNoodle();
			game.advance(17_000);
			game.plate(1, 1, "c1");

			game.advance(5_000);

			assertThat(game.score()).isEqualTo(-10);
		}
	}

	@Nested
	@DisplayName("断られるとき（5.2 の順番）")
	class Rejected {

		@Test
		@DisplayName("空のざるからは入れられない（ZARU_EMPTY）")
		void zaruEmpty() {
			Game game = gameWithReadyNoodle();

			assertViolation(() -> game.plate(2, 1, "c1"), RuleViolation.Code.ZARU_EMPTY);
		}

		@Test
		@DisplayName("ゆで中の麺は入れられない（NOT_BOILED）")
		void notBoiled() {
			Game game = gameWithReadyNoodle();
			game.boil(2);

			assertViolation(() -> game.plate(2, 1, "c1"), RuleViolation.Code.NOT_BOILED);
		}

		@Test
		@DisplayName("麺が入っている丼には入れられない（BOWL_IN_USE）")
		void bowlInUse() {
			Game game = gameWithReadyNoodle();
			game.boil(2);
			game.advance(20_000);
			game.plate(1, 1, "c1");

			assertViolation(() -> game.plate(2, 1, "c2"), RuleViolation.Code.BOWL_IN_USE);
		}

		@Test
		@DisplayName("席にいない客は指定できない（CUSTOMER_NOT_SEATED）")
		void customerNotSeated() {
			Game game = gameWithReadyNoodle();

			assertViolation(() -> game.plate(1, 1, "c9"), RuleViolation.Code.CUSTOMER_NOT_SEATED);
		}

		@Test
		@DisplayName("丼を持っている客には、2つ目の丼を作れない（ALREADY_HAS_BOWL）")
		void alreadyHasBowl() {
			Game game = gameWithReadyNoodle();
			game.boil(2);
			game.advance(20_000);
			game.plate(1, 1, "c1");

			assertViolation(() -> game.plate(2, 2, "c1"), RuleViolation.Code.ALREADY_HAS_BOWL);
		}

		@Test
		@DisplayName("ざるが空で丼もふさがっていたら、ざるの方（ZARU_EMPTY）を先に返す")
		void zaruCheckedBeforeBowl() {
			Game game = gameWithReadyNoodle();
			game.plate(1, 1, "c1");

			assertViolation(() -> game.plate(1, 1, "c9"), RuleViolation.Code.ZARU_EMPTY);
		}

		@Test
		@DisplayName("ゆで中で客もいなければ、ゆで（NOT_BOILED）を先に返す")
		void boiledCheckedBeforeCustomer() {
			Game game = gameWithReadyNoodle();
			game.boil(2);

			assertViolation(() -> game.plate(2, 1, "c9"), RuleViolation.Code.NOT_BOILED);
		}

		@Test
		@DisplayName("丼がふさがっていて客もいなければ、丼（BOWL_IN_USE）を先に返す")
		void bowlCheckedBeforeCustomer() {
			Game game = gameWithReadyNoodle();
			game.boil(2);
			game.advance(20_000);
			game.plate(1, 1, "c1");

			assertViolation(() -> game.plate(2, 1, "c9"), RuleViolation.Code.BOWL_IN_USE);
		}

		@Test
		@DisplayName("断られたら、ざるの麺も丼もそのまま")
		void nothingChangesWhenRejected() {
			Game game = gameWithReadyNoodle();

			assertViolation(() -> game.plate(1, 1, "c9"), RuleViolation.Code.CUSTOMER_NOT_SEATED);

			assertThat(game.zaru(1).state()).isEqualTo(ZaruState.READY);
			assertThat(game.bowls().getFirst().state()).isEqualTo(BowlState.EMPTY);
		}

		@Test
		@DisplayName("一時停止中は入れられない（NOT_RUNNING）")
		void notRunning() {
			Game game = gameWithReadyNoodle();
			game.pause(PauseReason.MANUAL);

			assertViolation(() -> game.plate(1, 1, "c1"), RuleViolation.Code.NOT_RUNNING);
		}
	}

	@Nested
	@DisplayName("丼を持った客が期限切れで帰る")
	class Abandon {

		/** c1 に丼1を作ってから、c1 が帰る時刻（105000）まで進めた営業。 */
		private Game gameAfterOwnerLeft() {
			Game game = gameWithReadyNoodle();
			game.plate(1, 1, "c1");
			game.advance(85_000);
			return game;
		}

		@Test
		@DisplayName("丼は「退店」（ABANDONED）になり、ひも付けが外れる")
		void bowlIsAbandoned() {
			Bowl bowl = gameAfterOwnerLeft().bowls().getFirst();

			assertThat(bowl.state()).isEqualTo(BowlState.ABANDONED);
			assertThat(bowl.customerId()).isNull();
		}

		@Test
		@DisplayName("退店の丼の麺はそのまま残る")
		void noodleRemains() {
			assertThat(gameAfterOwnerLeft().bowls().getFirst().noodleId()).isEqualTo("n1");
		}

		@Test
		@DisplayName("DEADLINE_OUT に、持っていた丼の番号が入る")
		void eventHasBowl() {
			GameEvent out = gameAfterOwnerLeft().eventsSince(0).stream()
					.filter(event -> event.type() == EventType.DEADLINE_OUT).findFirst().orElseThrow();

			assertThat(out.bowl()).isEqualTo(1);
		}

		@Test
		@DisplayName("退店の丼に、別の客の麺は入れられない（BOWL_IN_USE）")
		void abandonedBowlIsInUse() {
			Game game = gameAfterOwnerLeft();
			game.boil(1);
			game.advance(20_000);

			assertViolation(() -> game.plate(1, 1, "c2"), RuleViolation.Code.BOWL_IN_USE);
		}

		@Test
		@DisplayName("退店の丼に入れてあった具材は、そのまま残る")
		void ingredientsRemain() {
			Game game = gameWithReadyNoodle();
			game.plate(1, 1, "c1");
			game.putIngredient(1, Ingredient.YASAI, Amount.MASHI);

			game.advance(85_000);

			assertThat(game.bowl(1).state()).isEqualTo(BowlState.ABANDONED);
			assertThat(game.bowl(1).ingredients()).containsExactly(entry(Ingredient.YASAI, Amount.MASHI));
		}
	}
}
