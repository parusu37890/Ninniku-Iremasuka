package io.github.parusu37890.ninniku.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/** 時計の差し替えと通信の切断（基本設計 3.1・3.2・3.4、詳細設計 5.2・6.3）。 */
class TimeKeeperTest {

	private final MutableClock clock = new MutableClock();
	private final Game game = new Game(TestRules.defaults(), ScriptedCustomerSource.every(20_000));

	private TimeKeeper realTime() {
		return new TimeKeeper(ClockType.REAL, clock, TestRules.defaults());
	}

	private TimeKeeper manual() {
		return new TimeKeeper(ClockType.MANUAL, clock, TestRules.defaults());
	}

	/** 実時間で、リクエストが1秒ごとに届く。 */
	private void pollEverySecond(TimeKeeper keeper, int times) {
		for (int i = 0; i < times; i++) {
			clock.tick(1_000);
			keeper.catchUp(game);
		}
	}

	@Nested
	@DisplayName("実時間の時計")
	class RealTime {

		@Test
		@DisplayName("リクエストが届くたびに、前回からの実時間ぶんゲームの時間が進む")
		void advancesByElapsedTime() {
			TimeKeeper keeper = realTime();

			pollEverySecond(keeper, 3);
			clock.tick(1_500);
			keeper.catchUp(game);

			assertThat(game.phase()).isEqualTo(Phase.RUNNING);
			assertThat(game.gameTimeMs()).isEqualTo(1_500);
		}

		@Test
		@DisplayName("100ミリ秒に満たない端数は、次のリクエストに繰り越す")
		void carriesRemainder() {
			TimeKeeper keeper = realTime();
			pollEverySecond(keeper, 3);

			clock.tick(250);
			keeper.catchUp(game);
			clock.tick(50);
			keeper.catchUp(game);

			assertThat(game.gameTimeMs()).isEqualTo(300);
		}

		@Test
		@DisplayName("1.9秒あいても、そのぶん時間が進む")
		void advancesJustBeforeTimeout() {
			TimeKeeper keeper = realTime();
			pollEverySecond(keeper, 3);

			clock.tick(1_900);
			keeper.catchUp(game);

			assertThat(game.phase()).isEqualTo(Phase.RUNNING);
			assertThat(game.gameTimeMs()).isEqualTo(1_900);
		}

		@Test
		@DisplayName("一時停止中に届いたリクエストでは、時間は進まない")
		void noAdvanceWhilePaused() {
			TimeKeeper keeper = realTime();
			pollEverySecond(keeper, 4);
			game.pause(PauseReason.MANUAL);

			pollEverySecond(keeper, 10);

			assertThat(game.gameTimeMs()).isEqualTo(1_000);
		}

		@Test
		@DisplayName("再開したあとは、再開のリクエストの時刻から数える")
		void countsFromResumeRequest() {
			TimeKeeper keeper = realTime();
			pollEverySecond(keeper, 4);
			game.pause(PauseReason.MANUAL);
			clock.tick(30_000);
			keeper.catchUp(game);
			game.resume();

			clock.tick(1_000);
			keeper.catchUp(game);

			assertThat(game.phase()).isEqualTo(Phase.COUNTDOWN);
			assertThat(game.countdownRemainingMs()).isEqualTo(2_000);
		}
	}

	@Nested
	@DisplayName("通信の切断")
	class Disconnect {

		@Test
		@DisplayName("営業中に2秒以上あいてリクエストが届いたら、時間を進めずに DISCONNECTED で一時停止する")
		void pausesWhenDisconnected() {
			TimeKeeper keeper = realTime();
			pollEverySecond(keeper, 4);

			clock.tick(2_000);
			keeper.catchUp(game);

			assertThat(game.phase()).isEqualTo(Phase.PAUSED);
			assertThat(game.pauseReason()).isEqualTo(PauseReason.DISCONNECTED);
			assertThat(game.gameTimeMs()).isEqualTo(1_000);
		}

		@Test
		@DisplayName("切断で止めたときは、繰り越していた端数も捨てる")
		void dropsRemainderOnDisconnect() {
			TimeKeeper keeper = realTime();
			pollEverySecond(keeper, 3);
			clock.tick(1_050);
			keeper.catchUp(game);
			clock.tick(5_000);
			keeper.catchUp(game);
			game.resume();
			pollEverySecond(keeper, 3);

			clock.tick(50);
			keeper.catchUp(game);

			assertThat(game.gameTimeMs()).isEqualTo(1_000);
		}

		@Test
		@DisplayName("カウントダウン中に2秒以上あいても、DISCONNECTED で一時停止する")
		void pausesDuringCountdown() {
			TimeKeeper keeper = realTime();
			pollEverySecond(keeper, 1);

			clock.tick(2_500);
			keeper.catchUp(game);

			assertThat(game.phase()).isEqualTo(Phase.PAUSED);
			assertThat(game.pauseReason()).isEqualTo(PauseReason.DISCONNECTED);
		}

		@Test
		@DisplayName("切断のあとも、再開すればカウントダウンからやり直せる")
		void canResumeAfterDisconnect() {
			TimeKeeper keeper = realTime();
			pollEverySecond(keeper, 4);
			clock.tick(10_000);
			keeper.catchUp(game);

			game.resume();
			pollEverySecond(keeper, 3);

			assertThat(game.phase()).isEqualTo(Phase.RUNNING);
		}

		@Test
		@DisplayName("終わった営業では、何秒あいても何も起きない")
		void nothingHappensAfterGameOver() {
			Game over = new Game(TestRules.defaults(), ScriptedCustomerSource.every(10_000_000).intervals(100, 100));
			TimeKeeper keeper = realTime();
			over.advance(3_000 + 105_100);

			clock.tick(60_000);
			keeper.catchUp(over);

			assertThat(over.phase()).isEqualTo(Phase.GAME_OVER);
		}

		@Test
		@DisplayName("手動の一時停止中に2秒以上あいても、止まった理由は MANUAL のまま")
		void keepsManualReason() {
			TimeKeeper keeper = realTime();
			pollEverySecond(keeper, 4);
			game.pause(PauseReason.MANUAL);

			clock.tick(30_000);
			keeper.catchUp(game);

			assertThat(game.pauseReason()).isEqualTo(PauseReason.MANUAL);
		}
	}

	@Nested
	@DisplayName("手動の時計")
	class Manual {

		@Test
		@DisplayName("実時間がたっても、ゲームの時間は進まない")
		void realTimeDoesNotAdvance() {
			TimeKeeper keeper = manual();

			pollEverySecond(keeper, 10);

			assertThat(game.phase()).isEqualTo(Phase.COUNTDOWN);
			assertThat(game.countdownRemainingMs()).isEqualTo(3_000);
		}

		@Test
		@DisplayName("何秒あいても、通信の切断とみなさない")
		void neverDisconnects() {
			TimeKeeper keeper = manual();
			keeper.advanceManually(game, 3_000);

			clock.tick(60_000);
			keeper.catchUp(game);

			assertThat(game.phase()).isEqualTo(Phase.RUNNING);
		}

		@Test
		@DisplayName("「時間を進める」で、指定したぶんだけ進む")
		void advancesManually() {
			TimeKeeper keeper = manual();

			keeper.advanceManually(game, 3_000 + 4_200);

			assertThat(game.gameTimeMs()).isEqualTo(4_200);
		}

		@Test
		@DisplayName("実時間の営業で「時間を進める」を呼ぶと、CLOCK_NOT_MANUAL で断る")
		void rejectsManualAdvanceOnRealClock() {
			TimeKeeper keeper = realTime();

			assertThatThrownBy(() -> keeper.advanceManually(game, 1_000))
					.isInstanceOfSatisfying(RuleViolation.class,
							violation -> assertThat(violation.code()).isEqualTo(RuleViolation.Code.CLOCK_NOT_MANUAL));
		}
	}
}
