package io.github.parusu37890.ninniku.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** 提供する・丼を捨てる（詳細設計 3.5・4.2・5.2・5.4、受け入れ条件 8・9・20・21）。 */
class ServeTest {

	/** c1 は時刻0に席1、c2 は時刻30000に席2に座る。 */
	private static final int INTERVAL = 30_000;

	private static final Order CHEESE_ORDER = new Order(Map.of(
			Ingredient.YASAI, Amount.MASHI,
			Ingredient.NINNIKU, Amount.FUTSU,
			Ingredient.ABURA, Amount.SUKUNAME,
			Ingredient.CHEESE, Amount.ARI));

	/**
	 * c1（チーズの注文）と c2（普通の注文）が座り、ざる1・2の麺がゆで上がった営業（時刻50000）。
	 * c1 は時刻105000に期限切れで帰る。c2 はそれより後まで残る。
	 */
	private Game gameWithTwoCustomers() {
		Game game = new Game(TestRules.defaults(),
				ScriptedCustomerSource.every(INTERVAL).orders(CHEESE_ORDER, ScriptedCustomerSource.PLAIN_ORDER));
		game.advance(3_000);
		game.advance(30_000);
		game.boil(1);
		game.boil(2);
		game.advance(20_000);
		return game;
	}

	/** 丼の中身を注文どおりに入れる。 */
	private static void fill(Game game, int bowlNo, Order order) {
		order.items().forEach((ingredient, amount) -> game.putIngredient(bowlNo, ingredient, amount));
	}

	private static GameEvent lastEvent(Game game) {
		return game.eventsSince(0).getLast();
	}

	private static void assertViolation(Runnable action, RuleViolation.Code code) {
		assertThatThrownBy(action::run)
				.isInstanceOfSatisfying(RuleViolation.class, violation -> assertThat(violation.code()).isEqualTo(code));
	}

	@Nested
	@DisplayName("正しく出したとき")
	class Correct {

		private Game served() {
			Game game = gameWithTwoCustomers();
			game.plate(1, 2, "c1");
			fill(game, 2, CHEESE_ORDER);
			game.serve(2, "c1");
			return game;
		}

		@Test
		@DisplayName("基本点100が入る")
		void addsBaseScore() {
			assertThat(served().score()).isEqualTo(100);
		}

		@Test
		@DisplayName("提供杯数が1増える")
		void countsServed() {
			assertThat(served().servedCount()).isEqualTo(1);
		}

		@Test
		@DisplayName("SERVE_CORRECT の出来事に、客・麺・丼・席が入る")
		void event() {
			GameEvent event = lastEvent(served());

			assertThat(event.type()).isEqualTo(EventType.SERVE_CORRECT);
			assertThat(event.points()).isEqualTo(100);
			assertThat(event.customerId()).isEqualTo("c1");
			assertThat(event.noodleId()).isEqualTo("n1");
			assertThat(event.bowl()).isEqualTo(2);
			assertThat(event.seat()).isEqualTo(1);
		}

		@Test
		@DisplayName("客はすぐ帰り、席が空く")
		void customerLeaves() {
			assertThat(served().seat(1).customer()).isNull();
		}

		@Test
		@DisplayName("丼は新しい空の丼に替わる")
		void bowlResets() {
			Bowl bowl = served().bowl(2);

			assertThat(bowl.state()).isEqualTo(BowlState.EMPTY);
			assertThat(bowl.noodleId()).isNull();
			assertThat(bowl.ingredients()).isEmpty();
		}

		@Test
		@DisplayName("頼まれていないトッピングが入っていなければ、入れていないトッピングの扱いは合っている")
		void absentToppingMatches() {
			Game game = gameWithTwoCustomers();
			game.plate(1, 1, "c2");
			fill(game, 1, ScriptedCustomerSource.PLAIN_ORDER);

			game.serve(1, "c2");

			assertThat(lastEvent(game).type()).isEqualTo(EventType.SERVE_CORRECT);
		}

		@Test
		@DisplayName("期限を過ぎた客（OVERDUE）に出しても、基本点は減らず、アウトにもならない")
		void overdueCustomerGetsFullScore() {
			Game game = gameWithTwoCustomers();
			game.discardNoodle(2);
			game.plate(1, 1, "c1");
			fill(game, 1, CHEESE_ORDER);
			game.advance(45_000);
			assertThat(game.seat(1).customer().state()).isEqualTo(CustomerState.OVERDUE);

			game.serve(1, "c1");

			assertThat(game.score()).isEqualTo(100);
			assertThat(game.outs()).isZero();
		}

		@Test
		@DisplayName("出したあとは、その客の期限でアウトにならない")
		void servedCustomerNeverTimesOut() {
			Game game = served();

			game.advance(60_000);

			assertThat(game.outs()).isZero();
		}
	}

	@Nested
	@DisplayName("誤って出したとき")
	class Wrong {

		@Test
		@DisplayName("量が1つ違えば SERVE_WRONG で50点減り、提供杯数は増えない")
		void wrongAmount() {
			Game game = gameWithTwoCustomers();
			game.plate(1, 1, "c1");
			fill(game, 1, CHEESE_ORDER);
			game.putIngredient(1, Ingredient.YASAI, Amount.FUTSU);

			game.serve(1, "c1");

			assertThat(lastEvent(game).type()).isEqualTo(EventType.SERVE_WRONG);
			assertThat(game.score()).isEqualTo(-50);
			assertThat(game.servedCount()).isZero();
		}

		@Test
		@DisplayName("頼まれていない具材が入っていれば SERVE_WRONG")
		void extraIngredient() {
			Game game = gameWithTwoCustomers();
			game.plate(1, 1, "c1");
			fill(game, 1, CHEESE_ORDER);
			game.putIngredient(1, Ingredient.KARAME, Amount.ARI);

			game.serve(1, "c1");

			assertThat(lastEvent(game).type()).isEqualTo(EventType.SERVE_WRONG);
		}

		@Test
		@DisplayName("頼まれた具材が足りなければ SERVE_WRONG")
		void missingIngredient() {
			Game game = gameWithTwoCustomers();
			game.plate(1, 1, "c1");
			fill(game, 1, CHEESE_ORDER);
			game.putIngredient(1, Ingredient.CHEESE, Amount.NASHI);

			game.serve(1, "c1");

			assertThat(lastEvent(game).type()).isEqualTo(EventType.SERVE_WRONG);
		}

		@Test
		@DisplayName("誤提供でも客は帰り、アウトにはならない")
		void leavesWithoutOut() {
			Game game = gameWithTwoCustomers();
			game.plate(1, 1, "c1");

			game.serve(1, "c1");

			assertThat(game.seat(1).customer()).isNull();
			assertThat(game.outs()).isZero();
		}

		@Test
		@DisplayName("SERVE_WRONG の出来事に、−50 と客・麺・丼・席が入る")
		void event() {
			Game game = gameWithTwoCustomers();
			game.plate(1, 2, "c1");

			game.serve(2, "c1");

			assertThat(lastEvent(game)).isEqualTo(new GameEvent(
					5, 50_000, EventType.SERVE_WRONG, -50, "c1", "n1", null, 2, 1, null));
		}

		@ParameterizedTest(name = "{0}")
		@EnumSource(Ingredient.class)
		@DisplayName("どの具材でも、1つだけ違えば SERVE_WRONG")
		void anySingleDifference(Ingredient ingredient) {
			Game game = gameWithTwoCustomers();
			game.plate(1, 1, "c1");
			fill(game, 1, CHEESE_ORDER);
			// ヤサイ・ニンニク・アブラは頼まれていない量にし、ほかは付ける・付けないを逆にする
			Amount different = switch (ingredient) {
				case YASAI, NINNIKU, ABURA -> Amount.MASHIMASHI;
				case CHEESE -> Amount.NASHI;
				case KARAME, TAMANEGI, UZURA -> Amount.ARI;
			};
			game.putIngredient(1, ingredient, different);

			game.serve(1, "c1");

			assertThat(lastEvent(game).type()).isEqualTo(EventType.SERVE_WRONG);
		}
	}

	@Nested
	@DisplayName("受け取った客の注文で判定する")
	class JudgedByReceiver {

		@Test
		@DisplayName("c1 の丼を c2 へ出すと、c2 の注文と比べる")
		void comparesWithReceiver() {
			Game game = gameWithTwoCustomers();
			game.plate(1, 1, "c1");
			fill(game, 1, ScriptedCustomerSource.PLAIN_ORDER);

			game.serve(1, "c2");

			assertThat(lastEvent(game).type()).isEqualTo(EventType.SERVE_CORRECT);
			assertThat(lastEvent(game).customerId()).isEqualTo("c2");
		}

		@Test
		@DisplayName("ひも付いていた客 c1 は席に残り、丼を持たない客に戻る（もう一度麺を入れられる）")
		void originalCustomerStays() {
			Game game = gameWithTwoCustomers();
			game.plate(1, 1, "c1");
			game.serve(1, "c2");

			game.plate(2, 3, "c1");

			assertThat(game.seat(1).customer().id()).isEqualTo("c1");
			assertThat(game.bowl(3).customerId()).isEqualTo("c1");
		}

		@Test
		@DisplayName("受け取った客が別の丼を持っていたら、その丼は退店（ABANDONED）になる")
		void receiversOtherBowlAbandoned() {
			Game game = gameWithTwoCustomers();
			game.plate(1, 1, "c1");
			game.plate(2, 2, "c2");

			game.serve(1, "c2");

			assertThat(game.bowl(2).state()).isEqualTo(BowlState.ABANDONED);
			assertThat(game.bowl(2).customerId()).isNull();
		}

		@Test
		@DisplayName("退店の丼を席の客へ出せる")
		void abandonedBowl() {
			Game game = gameWithTwoCustomers();
			game.plate(1, 1, "c1");
			fill(game, 1, ScriptedCustomerSource.PLAIN_ORDER);
			game.advance(55_000);
			assertThat(game.bowl(1).state()).isEqualTo(BowlState.ABANDONED);

			game.serve(1, "c2");

			assertThat(lastEvent(game).type()).isEqualTo(EventType.SERVE_CORRECT);
			assertThat(game.bowl(1).state()).isEqualTo(BowlState.EMPTY);
		}

		@Test
		@DisplayName("別の丼を受け取って退店になった丼も、麺と具材は残る")
		void receiversOtherBowlKeepsContents() {
			Game game = gameWithTwoCustomers();
			game.plate(1, 1, "c1");
			game.plate(2, 2, "c2");
			game.putIngredient(2, Ingredient.ABURA, Amount.MASHI);

			game.serve(1, "c2");

			assertThat(game.bowl(2).noodleId()).isEqualTo("n2");
			assertThat(game.bowl(2).ingredients()).isEqualTo(Map.of(Ingredient.ABURA, Amount.MASHI));
		}
	}

	@Nested
	@DisplayName("提供を断るとき")
	class Rejected {

		@Test
		@DisplayName("麺が入っていない丼は NO_NOODLES で、減点しない")
		void noNoodles() {
			Game game = gameWithTwoCustomers();

			assertViolation(() -> game.serve(1, "c1"), RuleViolation.Code.NO_NOODLES);
			assertThat(game.score()).isZero();
		}

		@Test
		@DisplayName("席にいない客は CUSTOMER_NOT_SEATED")
		void notSeated() {
			Game game = gameWithTwoCustomers();
			game.plate(1, 1, "c1");

			assertViolation(() -> game.serve(1, "c9"), RuleViolation.Code.CUSTOMER_NOT_SEATED);
		}

		@Test
		@DisplayName("麺が入っていない丼で、席にいない客を指定したら NO_NOODLES を先に返す")
		void checkOrder() {
			Game game = gameWithTwoCustomers();

			assertViolation(() -> game.serve(1, "c9"), RuleViolation.Code.NO_NOODLES);
		}

		@Test
		@DisplayName("一時停止中なら NOT_RUNNING")
		void notRunning() {
			Game game = gameWithTwoCustomers();
			game.plate(1, 1, "c1");
			game.pause(PauseReason.MANUAL);

			assertViolation(() -> game.serve(1, "c1"), RuleViolation.Code.NOT_RUNNING);
		}
	}

	@Nested
	@DisplayName("丼を捨てる")
	class DiscardBowl {

		@Test
		@DisplayName("ひも付いた丼を捨てると空の丼に替わり、減点しない")
		void assigned() {
			Game game = gameWithTwoCustomers();
			game.plate(1, 1, "c1");
			game.putIngredient(1, Ingredient.YASAI, Amount.MASHI);

			game.discardBowl(1);

			assertThat(game.bowl(1).state()).isEqualTo(BowlState.EMPTY);
			assertThat(game.bowl(1).ingredients()).isEmpty();
			assertThat(game.score()).isZero();
		}

		@Test
		@DisplayName("ひも付いていた客は席に残り、もう一度麺を入れられる")
		void customerCanBeReplated() {
			Game game = gameWithTwoCustomers();
			game.plate(1, 1, "c1");
			game.discardBowl(1);

			game.plate(2, 1, "c1");

			assertThat(game.bowl(1).customerId()).isEqualTo("c1");
		}

		@Test
		@DisplayName("退店の丼を捨てると空の丼に替わる")
		void abandoned() {
			Game game = gameWithTwoCustomers();
			game.plate(1, 1, "c1");
			game.advance(55_000);

			game.discardBowl(1);

			assertThat(game.bowl(1).state()).isEqualTo(BowlState.EMPTY);
		}

		@Test
		@DisplayName("空の丼を捨てても、何もせず成功する")
		void emptyIsNoop() {
			Game game = gameWithTwoCustomers();
			long lastSeq = game.lastEventSeq();

			game.discardBowl(1);

			assertThat(game.bowl(1).state()).isEqualTo(BowlState.EMPTY);
			assertThat(game.lastEventSeq()).isEqualTo(lastSeq);
		}

		@Test
		@DisplayName("一時停止中なら NOT_RUNNING")
		void notRunning() {
			Game game = gameWithTwoCustomers();
			game.pause(PauseReason.MANUAL);

			assertViolation(() -> game.discardBowl(1), RuleViolation.Code.NOT_RUNNING);
		}
	}

	@Nested
	@DisplayName("結果の内訳（受け入れ条件 12）")
	class Result {

		/**
		 * 正しい提供1回（+100）、ざる2の麺の伸び3回（−15）、誤提供1回（−50）のあと、
		 * 残りの客を放っておいて3アウトで終わった営業。
		 */
		private Game finished() {
			Game game = gameWithTwoCustomers();
			game.plate(1, 1, "c1");
			fill(game, 1, CHEESE_ORDER);
			game.serve(1, "c1");
			game.advance(18_000);
			game.plate(2, 2, "c2");
			game.serve(2, "c2");
			game.advance(300_000);
			return game;
		}

		@Test
		@DisplayName("3アウトで終わる")
		void gameOver() {
			assertThat(finished().phase()).isEqualTo(Phase.GAME_OVER);
		}

		@Test
		@DisplayName("基本点の合計は正しい提供のぶん")
		void baseTotal() {
			assertThat(finished().result().baseTotal()).isEqualTo(100);
		}

		@Test
		@DisplayName("麺の伸びは、減点された麺の杯数と減点の合計")
		void soggy() {
			assertThat(finished().result().noodleSoggy()).isEqualTo(new GameResult.Penalty(1, -15));
		}

		@Test
		@DisplayName("誤提供は、回数と減点の合計")
		void wrong() {
			assertThat(finished().result().serveWrong()).isEqualTo(new GameResult.Penalty(1, -50));
		}

		@Test
		@DisplayName("基本点の合計に失点を足すと、スコアになる")
		void addsUpToScore() {
			Game game = finished();
			GameResult result = game.result();

			assertThat(result.baseTotal() + result.noodleSoggy().points() + result.serveWrong().points())
					.isEqualTo(game.score())
					.isEqualTo(35);
		}

		@Test
		@DisplayName("麺が2杯伸びたら2回と数え、スコアがマイナスでも内訳の合計と合う")
		void negativeScoreWithTwoSoggyNoodles() {
			Game game = gameWithTwoCustomers();
			game.advance(17_000);
			game.discardNoodle(1);
			game.discardNoodle(2);
			game.advance(300_000);
			GameResult result = game.result();

			assertThat(result.noodleSoggy()).isEqualTo(new GameResult.Penalty(2, -20));
			assertThat(result.baseTotal() + result.noodleSoggy().points() + result.serveWrong().points())
					.isEqualTo(game.score())
					.isEqualTo(-20);
		}
	}
}
