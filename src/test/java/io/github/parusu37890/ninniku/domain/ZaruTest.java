package io.github.parusu37890.ninniku.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/** ざるの麺（詳細設計 3.4・3.6・6.1・6.2、受け入れ条件 4・5）。 */
class ZaruTest {

	/** ほぼ来ないくらい長い来店の間隔。客の期限に邪魔されないように、席1の客しか来ない。 */
	private static final int RARELY = 10_000_000;

	/** カウントダウンを終えて RUNNING にした営業。客は c1 だけ（時刻105000で帰る）。 */
	private Game runningGame() {
		Game game = new Game(TestRules.defaults(), ScriptedCustomerSource.every(RARELY));
		game.advance(3_000);
		return game;
	}

	/** ざる1でゆで始めて、ゆで上がった直後（ゆで上がってから0ミリ秒）の営業。 */
	private Game gameWithReadyNoodle() {
		Game game = runningGame();
		game.boil(1);
		game.advance(20_000);
		return game;
	}

	private List<GameEvent> eventsOf(Game game, EventType type) {
		return game.eventsSince(0).stream().filter(event -> event.type() == type).toList();
	}

	private static void assertViolation(Runnable action, RuleViolation.Code code) {
		assertThatThrownBy(action::run)
				.isInstanceOfSatisfying(RuleViolation.class, violation -> assertThat(violation.code()).isEqualTo(code));
	}

	@Test
	@DisplayName("ざるは1〜4の4つで、始めは全部空。作業台の丼も1〜4の4つで、全部空")
	void fourEmptyZarusAndBowls() {
		Game game = runningGame();

		assertThat(game.zarus()).extracting(Zaru::no).containsExactly(1, 2, 3, 4);
		assertThat(game.zarus()).extracting(Zaru::state).containsOnly(ZaruState.EMPTY);
		assertThat(game.bowls()).extracting(Bowl::no).containsExactly(1, 2, 3, 4);
		assertThat(game.bowls()).extracting(Bowl::state).containsOnly(BowlState.EMPTY);
	}

	@Nested
	@DisplayName("ゆでる")
	class Boil {

		@Test
		@DisplayName("ゆで始めるとゆで中になり、ゆで上がりまでの残りは20秒")
		void startsBoiling() {
			Game game = runningGame();

			game.boil(2);

			Zaru zaru = game.zaru(2);
			assertThat(zaru.state()).isEqualTo(ZaruState.BOILING);
			assertThat(zaru.boilRemainingMs()).isEqualTo(20_000);
		}

		@Test
		@DisplayName("ゆで始めた麺に、n1、n2… と ID を振る")
		void noodleIdsAreSequential() {
			Game game = runningGame();

			game.boil(3);
			game.boil(1);

			assertThat(game.zaru(3).noodleId()).isEqualTo("n1");
			assertThat(game.zaru(1).noodleId()).isEqualTo("n2");
		}

		@Test
		@DisplayName("4つのざるで同時にゆでられる")
		void boilsInAllZarus() {
			Game game = runningGame();

			for (int no = 1; no <= 4; no++) {
				game.boil(no);
			}

			assertThat(game.zarus()).extracting(Zaru::state).containsOnly(ZaruState.BOILING);
		}

		@Test
		@DisplayName("ゆで始めた次の刻みから、残りが100ミリ秒ずつ減る")
		void boilRemainingDecreases() {
			Game game = runningGame();
			game.boil(1);

			game.advance(8_000);

			assertThat(game.zaru(1).boilRemainingMs()).isEqualTo(12_000);
		}

		@Test
		@DisplayName("20秒たつ前の刻みでは、まだゆで中")
		void stillBoilingBefore20s() {
			Game game = runningGame();
			game.boil(1);

			game.advance(19_900);

			assertThat(game.zaru(1).state()).isEqualTo(ZaruState.BOILING);
		}

		@Test
		@DisplayName("20秒たった刻みでゆで上がり、NOODLE_BOILED を記録する")
		void boiledAfter20s() {
			Game game = runningGame();
			game.advance(1_000);
			game.boil(4);

			game.advance(20_000);

			assertThat(game.zaru(4).state()).isEqualTo(ZaruState.READY);
			assertThat(game.zaru(4).boiledElapsedMs()).isZero();
			assertThat(eventsOf(game, EventType.NOODLE_BOILED)).containsExactly(new GameEvent(
					2, 21_000, EventType.NOODLE_BOILED, null, null, "n1", 4, null, null, null));
		}

		@Test
		@DisplayName("空でないざるでゆで始めると、ZARU_IN_USE で断る")
		void rejectsBusyZaru() {
			Game game = runningGame();
			game.boil(1);

			assertViolation(() -> game.boil(1), RuleViolation.Code.ZARU_IN_USE);
		}

		@Test
		@DisplayName("カウントダウン中にゆで始めると、NOT_RUNNING で断る")
		void rejectsDuringCountdown() {
			Game game = new Game(TestRules.defaults(), ScriptedCustomerSource.every(RARELY));

			assertViolation(() -> game.boil(1), RuleViolation.Code.NOT_RUNNING);
		}

		@Test
		@DisplayName("一時停止中にゆで始めると、NOT_RUNNING で断る")
		void rejectsWhilePaused() {
			Game game = runningGame();
			game.pause(PauseReason.MANUAL);

			assertViolation(() -> game.boil(1), RuleViolation.Code.NOT_RUNNING);
		}

		@Test
		@DisplayName("終わった営業でゆで始めると、GAME_OVER で断る")
		void rejectsAfterGameOver() {
			Game game = new Game(TestRules.defaults(), ScriptedCustomerSource.every(RARELY).intervals(100, 100));
			game.advance(3_000 + 105_100);

			assertViolation(() -> game.boil(1), RuleViolation.Code.GAME_OVER);
		}

		@Test
		@DisplayName("同じ刻みにゆで上がったら、ゆで始めた順ではなくざるの番号順に、4つとも知らせる")
		void boiledEventsInZaruOrder() {
			Game game = runningGame();
			for (int no = 4; no >= 1; no--) {
				game.boil(no);
			}

			game.advance(20_000);

			assertThat(eventsOf(game, EventType.NOODLE_BOILED)).extracting(GameEvent::zaru).containsExactly(1, 2, 3, 4);
		}
	}

	@Nested
	@DisplayName("伸びと減点")
	class Soggy {

		@Test
		@DisplayName("ゆで上がってから15秒までは、ゆで上がりのまま")
		void readyUntilGrace() {
			Game game = gameWithReadyNoodle();

			game.advance(15_000);

			assertThat(game.zaru(1).state()).isEqualTo(ZaruState.READY);
		}

		@Test
		@DisplayName("ゆで上がってから15.1秒の刻みで、伸び中になる")
		void soggyAfterGrace() {
			Game game = gameWithReadyNoodle();

			game.advance(15_100);

			assertThat(game.zaru(1).state()).isEqualTo(ZaruState.SOGGY);
		}

		@Test
		@DisplayName("伸び中になっても、16秒までは減点しない")
		void noPenaltyBefore16s() {
			Game game = gameWithReadyNoodle();

			game.advance(15_900);

			assertThat(eventsOf(game, EventType.NOODLE_SOGGY_PENALTY)).isEmpty();
		}

		@Test
		@DisplayName("ゆで上がってから16秒の刻みで、最初の −5 を記録する")
		void firstPenaltyAt16s() {
			Game game = gameWithReadyNoodle();

			game.advance(16_000);

			assertThat(eventsOf(game, EventType.NOODLE_SOGGY_PENALTY)).containsExactly(new GameEvent(
					3, 36_000, EventType.NOODLE_SOGGY_PENALTY, -5, null, "n1", 1, null, null, null));
			assertThat(game.score()).isEqualTo(-5);
		}

		@Test
		@DisplayName("そのあと1秒ごとに −5 する")
		void penaltyEverySecond() {
			Game game = gameWithReadyNoodle();

			game.advance(20_500);

			assertThat(eventsOf(game, EventType.NOODLE_SOGGY_PENALTY)).hasSize(5);
			assertThat(game.score()).isEqualTo(-25);
		}
	}

	@Nested
	@DisplayName("自動で捨てる")
	class AutoDiscard {

		@Test
		@DisplayName("ゆで上がってから30秒の刻みで、15回目の減点をしてから自動で捨てる")
		void discardsAfter30s() {
			Game game = gameWithReadyNoodle();

			game.advance(30_000);

			assertThat(game.zaru(1).state()).isEqualTo(ZaruState.EMPTY);
			assertThat(game.zaru(1).noodleId()).isNull();
			List<GameEvent> events = game.eventsSince(0);
			assertThat(events.get(events.size() - 2).type()).isEqualTo(EventType.NOODLE_SOGGY_PENALTY);
			assertThat(events.get(events.size() - 1)).isEqualTo(new GameEvent(
					events.size(), 50_000, EventType.NOODLE_DISCARDED, null, null, "n1", 1, null, null,
					DiscardReason.AUTO));
		}

		@Test
		@DisplayName("1杯の伸びの減点は、合計 −75（15回）で止まる")
		void penaltyCappedAt75() {
			Game game = gameWithReadyNoodle();

			game.advance(30_000);

			assertThat(eventsOf(game, EventType.NOODLE_SOGGY_PENALTY)).hasSize(15);
			assertThat(game.score()).isEqualTo(-75);
		}

		@Test
		@DisplayName("29.9秒の刻みでは、まだ捨てない")
		void notDiscardedBefore30s() {
			Game game = gameWithReadyNoodle();

			game.advance(29_900);

			assertThat(game.zaru(1).state()).isEqualTo(ZaruState.SOGGY);
		}

		@Test
		@DisplayName("自動で捨てても、アウトにはならない")
		void autoDiscardIsNotOut() {
			Game game = gameWithReadyNoodle();

			game.advance(30_000);

			assertThat(game.outs()).isZero();
		}

		@Test
		@DisplayName("同じざるで次にゆでた麺は、減点の上限（−75）を始めから数え直す")
		void penaltyCapIsPerNoodle() {
			Game game = gameWithReadyNoodle();
			game.advance(30_000);

			game.boil(1);
			game.advance(20_000 + 30_000);

			assertThat(game.score()).isEqualTo(-150);
		}
	}

	@Nested
	@DisplayName("手で捨てる")
	class ManualDiscard {

		@Test
		@DisplayName("ざるの麺を捨てると空になり、NOODLE_DISCARDED（MANUAL）を記録する")
		void discardsManually() {
			Game game = gameWithReadyNoodle();

			game.discardNoodle(1);

			assertThat(game.zaru(1).state()).isEqualTo(ZaruState.EMPTY);
			assertThat(eventsOf(game, EventType.NOODLE_DISCARDED)).singleElement()
					.satisfies(event -> {
						assertThat(event.noodleId()).isEqualTo("n1");
						assertThat(event.reason()).isEqualTo(DiscardReason.MANUAL);
					});
		}

		@Test
		@DisplayName("捨てても減点しない")
		void noPenaltyForDiscard() {
			Game game = gameWithReadyNoodle();

			game.discardNoodle(1);

			assertThat(game.score()).isZero();
		}

		@Test
		@DisplayName("ゆで中の麺も捨てられる")
		void discardsBoilingNoodle() {
			Game game = runningGame();
			game.boil(1);
			game.advance(5_000);

			game.discardNoodle(1);

			assertThat(game.zaru(1).state()).isEqualTo(ZaruState.EMPTY);
		}

		@Test
		@DisplayName("伸び中の麺を捨てると、伸びの減点はそこで止まり、それまでの減点は戻らない")
		void discardStopsPenalty() {
			Game game = gameWithReadyNoodle();
			game.advance(18_000);
			assertThat(game.score()).isEqualTo(-15);

			game.discardNoodle(1);
			game.advance(20_000);

			assertThat(game.score()).isEqualTo(-15);
		}

		@Test
		@DisplayName("捨てたざるで、またゆで始められる")
		void canBoilAgainAfterDiscard() {
			Game game = gameWithReadyNoodle();
			game.discardNoodle(1);

			game.boil(1);

			assertThat(game.zaru(1).state()).isEqualTo(ZaruState.BOILING);
			assertThat(game.zaru(1).noodleId()).isEqualTo("n2");
		}

		@Test
		@DisplayName("空のざるを捨てても、何もせずに成功する")
		void discardEmptyZaruDoesNothing() {
			Game game = runningGame();
			long before = game.lastEventSeq();

			game.discardNoodle(1);

			assertThat(game.lastEventSeq()).isEqualTo(before);
		}

		@Test
		@DisplayName("一時停止中に捨てると、NOT_RUNNING で断る")
		void rejectsWhilePaused() {
			Game game = gameWithReadyNoodle();
			game.pause(PauseReason.MANUAL);

			assertViolation(() -> game.discardNoodle(1), RuleViolation.Code.NOT_RUNNING);
		}
	}

	@Test
	@DisplayName("1刻みの中では、ざる → 客の期限 → 来店 の順に処理する")
	void tickOrder() {
		// c1（席1）は時刻105000で帰る。その刻みにゆで上がるようにゆで始め、同じ刻みに次の客も来るようにする。
		Game game = new Game(TestRules.defaults(), ScriptedCustomerSource.every(RARELY).intervals(105_000));
		game.advance(3_000 + 85_000);
		game.boil(1);

		game.advance(20_000);

		List<EventType> lastThree = game.eventsSince(0).stream().map(GameEvent::type).toList().subList(1, 4);
		assertThat(lastThree).containsExactly(
				EventType.NOODLE_BOILED, EventType.DEADLINE_OUT, EventType.CUSTOMER_ARRIVED);
	}
}
