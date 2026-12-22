package io.github.parusu37890.ninniku.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/** 麺を先に丼へ入れ、あとで客を選ぶ（詳細設計 3.5・4.2・5.2、NIN-64）。 */
class AssignBowlTest {

	/** 2人目の客が来るのは時刻 30000（席2）。c1 は席1で、時刻105000で帰る。 */
	private static final int INTERVAL = 30_000;

	/** ざる1と2の麺がゆで上がった直後（時刻20000）の営業。席1に c1 がいる。 */
	private Game gameWithReadyNoodles() {
		Game game = new Game(TestRules.defaults(), ScriptedCustomerSource.every(INTERVAL));
		game.advance(3_000);
		game.boil(1);
		game.boil(2);
		game.advance(20_000);
		return game;
	}

	/** 客を選ばずに、ざる1の麺を丼1に入れた営業。 */
	private Game gameWithUnassignedBowl() {
		Game game = gameWithReadyNoodles();
		game.plate(1, 1, null);
		return game;
	}

	private static void assertViolation(Runnable action, RuleViolation.Code code) {
		assertThatThrownBy(action::run)
				.isInstanceOfSatisfying(RuleViolation.class, violation -> assertThat(violation.code()).isEqualTo(code));
	}

	@Nested
	@DisplayName("客を選ばずに麺を入れる")
	class PlateWithoutCustomer {

		@Test
		@DisplayName("客を選ばずに入れると、丼は客なし（UNASSIGNED）になる")
		void unassigned() {
			Game game = gameWithUnassignedBowl();

			Bowl bowl = game.bowl(1);
			assertThat(bowl.state()).isEqualTo(BowlState.UNASSIGNED);
			assertThat(bowl.customerId()).isNull();
		}

		@Test
		@DisplayName("麺の ID が丼に移り、ざるは空になる")
		void movesNoodle() {
			Game game = gameWithUnassignedBowl();

			assertThat(game.bowl(1).noodleId()).isEqualTo("n1");
			assertThat(game.zaru(1).state()).isEqualTo(ZaruState.EMPTY);
		}

		@Test
		@DisplayName("客なしの丼にも、ほかの麺は入れられない（BOWL_IN_USE）")
		void bowlInUse() {
			Game game = gameWithUnassignedBowl();

			assertViolation(() -> game.plate(2, 1, null), RuleViolation.Code.BOWL_IN_USE);
		}

		@Test
		@DisplayName("客なしの丼に具材は入れられない（NO_CUSTOMER）")
		void noIngredients() {
			Game game = gameWithUnassignedBowl();

			assertViolation(() -> game.putIngredient(1, Ingredient.YASAI, Amount.MASHI), RuleViolation.Code.NO_CUSTOMER);
		}

		@Test
		@DisplayName("客なしの丼は提供できない（NO_CUSTOMER）")
		void cannotServe() {
			Game game = gameWithUnassignedBowl();

			assertViolation(() -> game.serve(1, "c1"), RuleViolation.Code.NO_CUSTOMER);
		}

		@Test
		@DisplayName("客なしの丼は捨てられ、空の丼に替わる")
		void canDiscard() {
			Game game = gameWithUnassignedBowl();

			game.discardBowl(1);

			assertThat(game.bowl(1).state()).isEqualTo(BowlState.EMPTY);
		}

		@Test
		@DisplayName("客なしの丼には、客を指定しても麺を入れられない（BOWL_IN_USE）")
		void bowlInUseEvenWithCustomer() {
			Game game = gameWithUnassignedBowl();

			assertViolation(() -> game.plate(2, 1, "c1"), RuleViolation.Code.BOWL_IN_USE);
		}

		@Test
		@DisplayName("客が決まっている丼には、客を選ばなくても麺を入れられない（BOWL_IN_USE）")
		void assignedBowlInUse() {
			Game game = gameWithReadyNoodles();
			game.plate(1, 1, "c1");

			assertViolation(() -> game.plate(2, 1, null), RuleViolation.Code.BOWL_IN_USE);
		}

		@Test
		@DisplayName("退店の丼には、客を選ばなくても麺を入れられない（BOWL_IN_USE）")
		void abandonedBowlInUse() {
			Game game = gameWithReadyNoodles();
			game.plate(1, 1, "c1");
			game.advance(85_000);
			assertThat(game.bowl(1).state()).isEqualTo(BowlState.ABANDONED);
			game.boil(1);
			game.advance(20_000);

			assertViolation(() -> game.plate(1, 1, null), RuleViolation.Code.BOWL_IN_USE);
		}

		@Test
		@DisplayName("客を選ばなくても、空のざる（ZARU_EMPTY）とゆで中の麺（NOT_BOILED）は断る")
		void checksZaruWithoutCustomer() {
			Game game = gameWithReadyNoodles();
			game.boil(4);

			assertViolation(() -> game.plate(3, 1, null), RuleViolation.Code.ZARU_EMPTY);
			assertViolation(() -> game.plate(4, 1, null), RuleViolation.Code.NOT_BOILED);
		}

		@Test
		@DisplayName("客なしの丼には、NASHI でも断る（NO_CUSTOMER）")
		void noIngredientsEvenNashi() {
			Game game = gameWithUnassignedBowl();

			assertViolation(() -> game.putIngredient(1, Ingredient.YASAI, Amount.NASHI), RuleViolation.Code.NO_CUSTOMER);
		}

		@Test
		@DisplayName("客なしの丼を席にいない客へ出そうとしたら、NO_CUSTOMER を先に返す")
		void serveChecksBowlFirst() {
			Game game = gameWithUnassignedBowl();

			assertViolation(() -> game.serve(1, "c9"), RuleViolation.Code.NO_CUSTOMER);
		}

		@Test
		@DisplayName("客が期限切れで帰っても、客なしの丼は変わらない")
		void staysWhenCustomerLeaves() {
			Game game = gameWithUnassignedBowl();

			game.advance(85_000);

			assertThat(game.outs()).isEqualTo(1);
			assertThat(game.bowl(1).state()).isEqualTo(BowlState.UNASSIGNED);
			assertThat(game.bowl(1).noodleId()).isEqualTo("n1");
		}
	}

	@Nested
	@DisplayName("あとで客を選ぶ")
	class Assign {

		@Test
		@DisplayName("客なしの丼を席の客にひも付けると、ASSIGNED になる")
		void assigns() {
			Game game = gameWithUnassignedBowl();

			game.assignBowl(1, "c1");

			Bowl bowl = game.bowl(1);
			assertThat(bowl.state()).isEqualTo(BowlState.ASSIGNED);
			assertThat(bowl.customerId()).isEqualTo("c1");
			assertThat(bowl.noodleId()).isEqualTo("n1");
		}

		@Test
		@DisplayName("ひも付けたあとは、具材を入れて提供できる")
		void canServeAfterAssign() {
			Game game = gameWithUnassignedBowl();
			game.assignBowl(1, "c1");
			ScriptedCustomerSource.PLAIN_ORDER.items().forEach((ingredient, amount) -> game.putIngredient(1, ingredient, amount));

			game.serve(1, "c1");

			assertThat(game.servedCount()).isEqualTo(1);
		}

		@Test
		@DisplayName("空の丼はひも付けられない（NO_NOODLES）")
		void emptyBowl() {
			Game game = gameWithUnassignedBowl();

			assertViolation(() -> game.assignBowl(2, "c1"), RuleViolation.Code.NO_NOODLES);
		}

		@Test
		@DisplayName("もう客が決まっている丼はひも付け直せない（BOWL_ASSIGNED）")
		void alreadyAssigned() {
			Game game = gameWithReadyNoodles();
			game.plate(1, 1, "c1");

			assertViolation(() -> game.assignBowl(1, "c1"), RuleViolation.Code.BOWL_ASSIGNED);
		}

		@Test
		@DisplayName("退店の丼は、別の客にひも付けられない（BOWL_ASSIGNED）")
		void abandonedBowl() {
			Game game = gameWithReadyNoodles();
			game.plate(1, 1, "c1");
			game.advance(85_000);
			assertThat(game.bowl(1).state()).isEqualTo(BowlState.ABANDONED);

			assertViolation(() -> game.assignBowl(1, "c2"), RuleViolation.Code.BOWL_ASSIGNED);
		}

		@Test
		@DisplayName("席にいない客にはひも付けられない（CUSTOMER_NOT_SEATED）")
		void customerNotSeated() {
			Game game = gameWithUnassignedBowl();

			assertViolation(() -> game.assignBowl(1, "c9"), RuleViolation.Code.CUSTOMER_NOT_SEATED);
		}

		@Test
		@DisplayName("もう丼を持っている客にはひも付けられない（ALREADY_HAS_BOWL）")
		void alreadyHasBowl() {
			Game game = gameWithReadyNoodles();
			game.plate(1, 1, "c1");
			game.plate(2, 2, null);

			assertViolation(() -> game.assignBowl(2, "c1"), RuleViolation.Code.ALREADY_HAS_BOWL);
		}

		@Test
		@DisplayName("丼の状態を先に調べる: 空の丼で客もいなければ NO_NOODLES")
		void checksBowlFirst() {
			Game game = gameWithUnassignedBowl();

			assertViolation(() -> game.assignBowl(2, "c9"), RuleViolation.Code.NO_NOODLES);
		}

		@Test
		@DisplayName("一時停止中はひも付けられない（NOT_RUNNING）")
		void notRunning() {
			Game game = gameWithUnassignedBowl();
			game.pause(PauseReason.MANUAL);

			assertViolation(() -> game.assignBowl(1, "c1"), RuleViolation.Code.NOT_RUNNING);
		}

		@Test
		@DisplayName("退店の丼で客もいなければ、BOWL_ASSIGNED を先に返す")
		void checksAbandonedBeforeCustomer() {
			Game game = gameWithReadyNoodles();
			game.plate(1, 1, "c1");
			game.advance(85_000);

			assertViolation(() -> game.assignBowl(1, "c9"), RuleViolation.Code.BOWL_ASSIGNED);
		}

		@Test
		@DisplayName("断られたら、丼は客なしのまま")
		void nothingChangesWhenRejected() {
			Game game = gameWithUnassignedBowl();

			assertViolation(() -> game.assignBowl(1, "c9"), RuleViolation.Code.CUSTOMER_NOT_SEATED);

			assertThat(game.bowl(1).state()).isEqualTo(BowlState.UNASSIGNED);
			assertThat(game.bowl(1).customerId()).isNull();
		}

		@Test
		@DisplayName("ひも付けた客は丼を持っている客になり、2つ目の麺は入れられない（ALREADY_HAS_BOWL）")
		void assignedCustomerHasBowl() {
			Game game = gameWithUnassignedBowl();
			game.assignBowl(1, "c1");

			assertViolation(() -> game.plate(2, 2, "c1"), RuleViolation.Code.ALREADY_HAS_BOWL);
		}
	}
}
