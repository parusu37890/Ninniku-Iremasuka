package io.github.parusu37890.ninniku.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.function.Consumer;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/** 営業の段階と、時間の進め方（基本設計 3.1・3.3・8.5、詳細設計 6.1・6.2）。 */
class GamePhaseTest {

	private Game newGame() {
		return new Game(TestRules.defaults(), ScriptedCustomerSource.every(20_000));
	}

	/** カウントダウンを終えて RUNNING にした営業。 */
	private Game runningGame() {
		Game game = newGame();
		game.advance(3_000);
		return game;
	}

	@Nested
	@DisplayName("カウントダウン")
	class Countdown {

		@Test
		@DisplayName("営業を始めると、カウントダウン中で残りは3000ミリ秒")
		void startsWithCountdown() {
			Game game = newGame();

			assertThat(game.phase()).isEqualTo(Phase.COUNTDOWN);
			assertThat(game.countdownRemainingMs()).isEqualTo(3_000);
		}

		@Test
		@DisplayName("カウントダウンは、たった時間のぶん減る")
		void countsDown() {
			Game game = newGame();

			game.advance(1_200);

			assertThat(game.phase()).isEqualTo(Phase.COUNTDOWN);
			assertThat(game.countdownRemainingMs()).isEqualTo(1_800);
		}

		@Test
		@DisplayName("3000ミリ秒たつと営業中になり、ゲーム内の時刻は0から始まる")
		void startsRunningAfterCountdown() {
			Game game = newGame();

			game.advance(3_000);

			assertThat(game.phase()).isEqualTo(Phase.RUNNING);
			assertThat(game.gameTimeMs()).isZero();
		}

		@Test
		@DisplayName("カウントダウンを超えたぶんは、ゲーム内の時刻に回る")
		void leftoverGoesToGameTime() {
			Game game = newGame();

			game.advance(3_500);

			assertThat(game.phase()).isEqualTo(Phase.RUNNING);
			assertThat(game.gameTimeMs()).isEqualTo(500);
		}

		@Test
		@DisplayName("カウントダウン中は、ゲーム内の時刻は進まない")
		void gameTimeStaysDuringCountdown() {
			Game game = newGame();

			game.advance(2_900);

			assertThat(game.gameTimeMs()).isZero();
		}
	}

	@Nested
	@DisplayName("100ミリ秒の刻み")
	class Ticks {

		@Test
		@DisplayName("営業中は、たった時間のぶんゲーム内の時刻が進む")
		void advancesGameTime() {
			Game game = runningGame();

			game.advance(12_300);

			assertThat(game.gameTimeMs()).isEqualTo(12_300);
		}

		@Test
		@DisplayName("100ミリ秒に満たない端数は、次に繰り越す")
		void carriesRemainder() {
			Game game = runningGame();

			game.advance(230);
			assertThat(game.gameTimeMs()).isEqualTo(200);

			game.advance(70);
			assertThat(game.gameTimeMs()).isEqualTo(300);
		}
	}

	@Nested
	@DisplayName("一時停止")
	class Pause {

		@Test
		@DisplayName("営業中に一時停止すると、一時停止中になり理由が残る")
		void pausesRunningGame() {
			Game game = runningGame();

			game.pause(PauseReason.MANUAL);

			assertThat(game.phase()).isEqualTo(Phase.PAUSED);
			assertThat(game.pauseReason()).isEqualTo(PauseReason.MANUAL);
		}

		@Test
		@DisplayName("一時停止中は、時間を進めてもゲーム内の時刻は進まない")
		void timeStopsWhilePaused() {
			Game game = runningGame();
			game.advance(5_000);
			game.pause(PauseReason.HIDDEN);

			game.advance(10_000);

			assertThat(game.gameTimeMs()).isEqualTo(5_000);
		}

		@Test
		@DisplayName("一時停止中にもう一度一時停止しても、理由は最初のまま")
		void secondPauseKeepsFirstReason() {
			Game game = runningGame();
			game.pause(PauseReason.HIDDEN);

			game.pause(PauseReason.MANUAL);

			assertThat(game.pauseReason()).isEqualTo(PauseReason.HIDDEN);
		}

		@Test
		@DisplayName("カウントダウン中も一時停止できる")
		void pausesDuringCountdown() {
			Game game = newGame();
			game.advance(1_000);

			game.pause(PauseReason.MANUAL);

			assertThat(game.phase()).isEqualTo(Phase.PAUSED);
		}

		@Test
		@DisplayName("一時停止すると、繰り越していた端数は捨てる")
		void pauseDropsRemainder() {
			Game game = runningGame();
			game.advance(50);
			game.pause(PauseReason.MANUAL);
			game.resume();
			game.advance(3_000);

			game.advance(50);

			assertThat(game.gameTimeMs()).isZero();
		}
	}

	@Nested
	@DisplayName("再開")
	class Resume {

		@Test
		@DisplayName("再開すると、カウントダウンを3000ミリ秒からやり直す")
		void resumeRestartsCountdown() {
			Game game = runningGame();
			game.pause(PauseReason.MANUAL);

			game.resume();

			assertThat(game.phase()).isEqualTo(Phase.COUNTDOWN);
			assertThat(game.countdownRemainingMs()).isEqualTo(3_000);
			assertThat(game.pauseReason()).isNull();
		}

		@Test
		@DisplayName("再開のカウントダウンが終わると、ゲーム内の時刻は止めたところから続く")
		void gameTimeContinuesAfterResume() {
			Game game = runningGame();
			game.advance(5_000);
			game.pause(PauseReason.MANUAL);
			game.resume();

			game.advance(3_200);

			assertThat(game.phase()).isEqualTo(Phase.RUNNING);
			assertThat(game.gameTimeMs()).isEqualTo(5_200);
		}

		@Test
		@DisplayName("カウントダウン中に止めて再開すると、カウントダウンを3000ミリ秒からやり直す")
		void pauseDuringCountdownRestartsCountdown() {
			Game game = newGame();
			game.advance(2_000);
			game.pause(PauseReason.MANUAL);

			game.resume();

			assertThat(game.countdownRemainingMs()).isEqualTo(3_000);
		}

		@Test
		@DisplayName("営業中に再開しても、何も変わらない")
		void resumeWhileRunningDoesNothing() {
			Game game = runningGame();
			game.advance(1_000);

			game.resume();

			assertThat(game.phase()).isEqualTo(Phase.RUNNING);
			assertThat(game.gameTimeMs()).isEqualTo(1_000);
		}

		@Test
		@DisplayName("カウントダウン中に再開しても、カウントダウンはやり直さない")
		void resumeDuringCountdownDoesNothing() {
			Game game = newGame();
			game.advance(1_000);

			game.resume();

			assertThat(game.countdownRemainingMs()).isEqualTo(2_000);
		}
	}

	/** 受け入れ条件 14: 止まっている間は、時刻だけでなくすべてのタイマーが止まる。 */
	@Nested
	@DisplayName("すべてのタイマーが止まる")
	class AllTimersStop {

		/**
		 * タイマーが全部動いている営業（時刻36500）で一時停止したもの。
		 * ざる1は伸び中（16.5秒）、ざる2はゆで中（残り8.5秒）、c1 は期限まで53.5秒、次の客は時刻40000に来る。
		 */
		private Game pausedGame() {
			Game game = new Game(TestRules.defaults(), ScriptedCustomerSource.every(40_000));
			game.advance(3_000);
			game.boil(1);
			game.advance(25_000);
			game.boil(2);
			game.advance(11_500);
			game.pause(PauseReason.HIDDEN);
			return game;
		}

		private void assertTimersAsPaused(Game game) {
			assertThat(game.zaru(1).boiledElapsedMs()).isEqualTo(16_500);
			assertThat(game.zaru(2).boilRemainingMs()).isEqualTo(8_500);
			assertThat(game.seat(1).customer().deadlineRemainingMs()).isEqualTo(53_500);
			assertThat(game.seat(2).isEmpty()).isTrue();
			assertThat(game.score()).isEqualTo(-5);
		}

		@Test
		@DisplayName("一時停止中は、ゆで・伸び・期限・来店が全部止まる")
		void whilePaused() {
			Game game = pausedGame();

			game.advance(600_000);

			assertTimersAsPaused(game);
		}

		@Test
		@DisplayName("再開のカウントダウン中も、全部止まったまま")
		void duringResumeCountdown() {
			Game game = pausedGame();
			game.resume();

			game.advance(2_900);

			assertTimersAsPaused(game);
		}

		@Test
		@DisplayName("カウントダウンが終わると、全部が止めたところから続く")
		void continueAfterCountdown() {
			Game game = pausedGame();
			game.advance(600_000);
			game.resume();

			game.advance(3_000 + 3_500);

			assertThat(game.zaru(1).boiledElapsedMs()).isEqualTo(20_000);
			assertThat(game.zaru(2).boilRemainingMs()).isEqualTo(5_000);
			assertThat(game.seat(1).customer().deadlineRemainingMs()).isEqualTo(50_000);
			assertThat(game.seat(2).customer().id()).isEqualTo("c2");
			assertThat(game.score()).isEqualTo(-25);
		}
	}

	/** ゲームの操作は営業中だけ受け付け、ルールより先に段階を調べる（詳細設計 5.2 の手順5、要件定義書 3.7）。 */
	@Nested
	@DisplayName("営業中でないときの操作")
	class OperationsOutsideRunning {

		/** 段階を見なければ、別のルール違反になるか、そのまま成功する操作。 */
		static Stream<Named<Consumer<Game>>> operations() {
			return Stream.of(
					Named.of("ゆで始める", game -> game.boil(1)),
					Named.of("麺を丼に入れる", game -> game.plate(1, 1, "c1")),
					Named.of("ざるの麺を捨てる", game -> game.discardNoodle(1)),
					Named.of("具材を入れる", game -> game.putIngredient(1, Ingredient.YASAI, Amount.FUTSU)),
					Named.of("丼を客にひも付ける", game -> game.assignBowl(1, "c1")),
					Named.of("提供する", game -> game.serve(1, "c1")),
					Named.of("丼を捨てる", game -> game.discardBowl(1)));
		}

		private void assertViolation(Runnable action, RuleViolation.Code code) {
			assertThatThrownBy(action::run).isInstanceOfSatisfying(RuleViolation.class,
					violation -> assertThat(violation.code()).isEqualTo(code));
		}

		@ParameterizedTest(name = "{0}")
		@MethodSource("operations")
		@DisplayName("カウントダウン中は NOT_RUNNING で断る")
		void duringCountdown(Consumer<Game> operation) {
			Game game = newGame();

			assertViolation(() -> operation.accept(game), RuleViolation.Code.NOT_RUNNING);
		}

		@ParameterizedTest(name = "{0}")
		@MethodSource("operations")
		@DisplayName("終わった営業では GAME_OVER で断る")
		void afterGameOver(Consumer<Game> operation) {
			Game game = runningGame();
			game.advance(600_000);
			assertThat(game.phase()).isEqualTo(Phase.GAME_OVER);

			assertViolation(() -> operation.accept(game), RuleViolation.Code.GAME_OVER);
		}
	}
}
