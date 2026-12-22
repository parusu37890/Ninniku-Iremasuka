package io.github.parusu37890.ninniku.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/** 提供期限とアウト、3アウトでの終わり（詳細設計 3.3・3.6・3.7・6.1・6.2、受け入れ条件 2・12）。 */
class DeadlineTest {

	/** ほぼ来ないくらい長い来店の間隔。 */
	private static final int RARELY = 10_000_000;

	/** カウントダウンを終えて RUNNING にした営業。 */
	private Game runningGame(ScriptedCustomerSource source) {
		Game game = new Game(TestRules.defaults(), source);
		game.advance(3_000);
		return game;
	}

	/** 客が1人だけ来る営業（c1、席1、提供期限90秒）。 */
	private Game gameWithOneCustomer() {
		return runningGame(ScriptedCustomerSource.every(RARELY));
	}

	/**
	 * 客が3人来て、だれにも提供しないまま3アウトで終わる営業。
	 * c1（席1、時刻0）と c2（席2、時刻100）は時刻105000で、c3（席3、時刻200）は時刻105100で帰る。
	 */
	private Game gameEndingWithThreeOuts() {
		Game game = runningGame(ScriptedCustomerSource.every(RARELY).intervals(100, 100));
		game.advance(105_100);
		return game;
	}

	private Customer customer(Game game, String id) {
		return game.seats().stream()
				.filter(seat -> !seat.isEmpty() && seat.customer().id().equals(id))
				.map(Seat::customer)
				.findFirst()
				.orElse(null);
	}

	private List<EventType> eventTypes(Game game) {
		return game.eventsSince(0).stream().map(GameEvent::type).toList();
	}

	@Nested
	@DisplayName("期限を減らす")
	class CountDown {

		@Test
		@DisplayName("座った次の刻みから、期限の残りが100ミリ秒ずつ減る")
		void decreasesEveryTick() {
			Game game = gameWithOneCustomer();

			game.advance(100);
			assertThat(customer(game, "c1").deadlineRemainingMs()).isEqualTo(89_900);

			game.advance(1_000);
			assertThat(customer(game, "c1").deadlineRemainingMs()).isEqualTo(88_900);
		}

		@Test
		@DisplayName("刻みの途中で座った客も、座った刻みでは期限を減らさない")
		void notDecreasedInArrivalTick() {
			Game game = runningGame(ScriptedCustomerSource.every(1_000));

			game.advance(1_000);
			Customer second = customer(game, "c2");
			assertThat(second.deadlineRemainingMs()).isEqualTo(second.deadlineMs());

			game.advance(100);
			assertThat(second.deadlineRemainingMs()).isEqualTo(second.deadlineMs() - 100);
		}

		@Test
		@DisplayName("期限の残りが0の間は、待っている状態のまま")
		void waitingAtZero() {
			Game game = gameWithOneCustomer();

			game.advance(90_000);

			assertThat(customer(game, "c1").deadlineRemainingMs()).isZero();
			assertThat(customer(game, "c1").state()).isEqualTo(CustomerState.WAITING);
		}

		@Test
		@DisplayName("期限の残りが負になった刻みで、期限を過ぎた状態（OVERDUE）になる")
		void overdueWhenNegative() {
			Game game = gameWithOneCustomer();

			game.advance(90_100);

			assertThat(customer(game, "c1").deadlineRemainingMs()).isEqualTo(-100);
			assertThat(customer(game, "c1").state()).isEqualTo(CustomerState.OVERDUE);
		}

		@Test
		@DisplayName("期限を過ぎても、帰るまでの15秒は減点もアウトもない")
		void noPenaltyWhileOverdue() {
			Game game = gameWithOneCustomer();

			game.advance(104_900);

			assertThat(customer(game, "c1").state()).isEqualTo(CustomerState.OVERDUE);
			assertThat(game.score()).isZero();
			assertThat(eventTypes(game)).containsExactly(EventType.CUSTOMER_ARRIVED);
		}
	}

	@Nested
	@DisplayName("期限切れで帰る")
	class Leave {

		@Test
		@DisplayName("期限を15秒過ぎる前の刻みでは、まだ席にいる")
		void staysUntilLimit() {
			Game game = gameWithOneCustomer();

			game.advance(104_900);

			assertThat(customer(game, "c1")).isNotNull();
			assertThat(game.outs()).isZero();
		}

		@Test
		@DisplayName("期限を15秒過ぎた刻みで客が帰り、席が空いて1アウトになる")
		void leavesAndCountsOut() {
			Game game = gameWithOneCustomer();

			game.advance(105_000);

			assertThat(game.seat(1).isEmpty()).isTrue();
			assertThat(game.outs()).isEqualTo(1);
		}

		@Test
		@DisplayName("DEADLINE_OUT には、客の ID と席の番号が入る")
		void deadlineOutEvent() {
			Game game = gameWithOneCustomer();

			game.advance(105_000);

			GameEvent out = game.eventsSince(1).get(0);
			assertThat(out).isEqualTo(new GameEvent(
					2, 105_000, EventType.DEADLINE_OUT, null, "c1", null, null, null, 1, null));
		}

		@Test
		@DisplayName("期限切れの客が帰った刻みに来た客は、空いた席に座れる")
		void newCustomerTakesFreedSeatInSameTick() {
			Game game = runningGame(ScriptedCustomerSource.every(1_000));
			game.advance(5_000);
			assertThat(game.seats()).noneMatch(Seat::isEmpty);

			game.advance(100_000);

			assertThat(game.seat(1).customer().id()).isEqualTo("c7");
		}

		@Test
		@DisplayName("満席で入店しなかった客には ID を振らないので、次に座った客が続きの番号になる")
		void turnedAwayCustomersGetNoId() {
			Game game = runningGame(ScriptedCustomerSource.every(1_000));

			game.advance(105_000);

			assertThat(eventTypes(game)).contains(EventType.CUSTOMER_TURNED_AWAY);
			assertThat(customer(game, "c7")).isNotNull();
		}

		@Test
		@DisplayName("同じ刻みに2人が期限切れになったら、座った順ではなく席の番号順に帰る")
		void leavesInSeatOrder() {
			// c1（席5、時刻0）と c2（席2、時刻100）は、どちらも時刻105000で帰る。
			Game game = runningGame(ScriptedCustomerSource.every(RARELY).intervals(100).seats(5, 2));

			game.advance(105_000);

			assertThat(game.eventsSince(2)).extracting(GameEvent::seat).containsExactly(2, 5);
		}
	}

	@Nested
	@DisplayName("3アウトで終わる")
	class GameOver {

		@Test
		@DisplayName("3アウト目で営業が終わり、DEADLINE_OUT のあとに GAME_OVER を記録する")
		void endsAtThirdOut() {
			Game game = gameEndingWithThreeOuts();

			assertThat(game.phase()).isEqualTo(Phase.GAME_OVER);
			assertThat(game.outs()).isEqualTo(3);
			assertThat(eventTypes(game)).endsWith(EventType.DEADLINE_OUT, EventType.GAME_OVER);
		}

		@Test
		@DisplayName("2アウトまでは営業が続く")
		void continuesUntilSecondOut() {
			Game game = runningGame(ScriptedCustomerSource.every(RARELY).intervals(100, 100));

			game.advance(105_000);

			assertThat(game.outs()).isEqualTo(2);
			assertThat(game.phase()).isEqualTo(Phase.RUNNING);
		}

		@Test
		@DisplayName("3アウト目が出た刻みでは、残りの席の期限を減らさない")
		void stopsRestOfTick() {
			// c4（席4、時刻300）を足す。3アウト目（席3）が出た刻みでは、席4は減らない。
			Game game = runningGame(ScriptedCustomerSource.every(RARELY).intervals(100, 100, 100));
			game.advance(105_000);
			int before = customer(game, "c4").deadlineRemainingMs();

			game.advance(100);

			assertThat(game.phase()).isEqualTo(Phase.GAME_OVER);
			assertThat(customer(game, "c4").deadlineRemainingMs()).isEqualTo(before);
		}

		@Test
		@DisplayName("終わったあとは、時間を進めてもゲーム内の時刻は進まない")
		void timeStopsAfterGameOver() {
			Game game = gameEndingWithThreeOuts();

			game.advance(60_000);

			assertThat(game.gameTimeMs()).isEqualTo(105_100);
		}

		@Test
		@DisplayName("3アウトで終わった刻みのあとの時間は捨てる")
		void dropsTimeAfterGameOver() {
			Game game = runningGame(ScriptedCustomerSource.every(RARELY).intervals(100, 100));

			game.advance(200_050);

			assertThat(game.gameTimeMs()).isEqualTo(105_100);
		}

		@Test
		@DisplayName("終わった営業は一時停止できない（GAME_OVER）")
		void cannotPauseAfterGameOver() {
			Game game = gameEndingWithThreeOuts();

			assertThatThrownBy(() -> game.pause(PauseReason.MANUAL))
					.isInstanceOfSatisfying(RuleViolation.class,
							violation -> assertThat(violation.code()).isEqualTo(RuleViolation.Code.GAME_OVER));
		}

		@Test
		@DisplayName("終わった営業は再開できない（GAME_OVER）")
		void cannotResumeAfterGameOver() {
			Game game = gameEndingWithThreeOuts();

			assertThatThrownBy(game::resume)
					.isInstanceOfSatisfying(RuleViolation.class,
							violation -> assertThat(violation.code()).isEqualTo(RuleViolation.Code.GAME_OVER));
		}

		@Test
		@DisplayName("3アウト目が出た刻みに来るはずの客は、座らない")
		void noArrivalInLastTick() {
			// 4人目は時刻 200 + 104900 = 105100（3アウト目の刻み）に来る予定にする。
			Game game = runningGame(ScriptedCustomerSource.every(RARELY).intervals(100, 100, 104_900));

			game.advance(105_100);

			assertThat(eventTypes(game)).filteredOn(EventType.CUSTOMER_ARRIVED::equals).hasSize(3);
			assertThat(game.eventsSince(6)).containsExactly(new GameEvent(
					7, 105_100, EventType.GAME_OVER, null, null, null, null, null, null, null));
		}

		@Test
		@DisplayName("アウトになっても、点数は減らない")
		void outsDoNotReduceScore() {
			assertThat(gameEndingWithThreeOuts().score()).isZero();
		}
	}

	@Nested
	@DisplayName("結果")
	class Result {

		@Test
		@DisplayName("営業中は、結果はない")
		void noResultWhileRunning() {
			Game game = gameWithOneCustomer();

			assertThat(game.result()).isNull();
		}

		@Test
		@DisplayName("終わると、期限切れのアウトの回数が結果に入る")
		void resultHasDeadlineOuts() {
			Game game = gameEndingWithThreeOuts();

			assertThat(game.result().deadlineOuts()).isEqualTo(3);
		}

		@Test
		@DisplayName("0回の失点も、結果に入る")
		void resultHasZeroPenalties() {
			Game game = gameEndingWithThreeOuts();

			GameResult result = game.result();
			assertThat(result.baseTotal()).isZero();
			assertThat(result.noodleSoggy()).isEqualTo(new GameResult.Penalty(0, 0));
			assertThat(result.serveWrong()).isEqualTo(new GameResult.Penalty(0, 0));
		}

		@Test
		@DisplayName("基本点の合計に失点を足すと、スコアになる")
		void resultAddsUpToScore() {
			Game game = gameEndingWithThreeOuts();

			GameResult result = game.result();
			int total = result.baseTotal() + result.noodleSoggy().points() + result.serveWrong().points();
			assertThat(total).isEqualTo(game.score());
		}
	}
}
