package io.github.parusu37890.ninniku.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import io.github.parusu37890.ninniku.domain.Amount;
import io.github.parusu37890.ninniku.domain.BowlState;
import io.github.parusu37890.ninniku.domain.ClockType;
import io.github.parusu37890.ninniku.domain.Ingredient;
import io.github.parusu37890.ninniku.domain.MutableClock;
import io.github.parusu37890.ninniku.domain.PauseReason;
import io.github.parusu37890.ninniku.domain.Phase;
import io.github.parusu37890.ninniku.domain.RuleViolation;
import io.github.parusu37890.ninniku.domain.TestRules;
import io.github.parusu37890.ninniku.dto.request.StartGameRequest;
import io.github.parusu37890.ninniku.dto.response.GameStateResponse;
import io.github.parusu37890.ninniku.repository.InMemoryGameRepository;

/** 営業を探して、時間を進めてから操作を渡す（詳細設計 5.2・6.3・9章）。 */
class GameServiceTest {

	private final MutableClock clock = new MutableClock();
	private final InMemoryGameRepository repository = new InMemoryGameRepository();
	private final GameService service = new GameService(repository, TestRules.defaults(), clock);

	private static void assertViolation(Runnable action, RuleViolation.Code code) {
		assertThatThrownBy(action::run)
				.isInstanceOfSatisfying(RuleViolation.class, violation -> assertThat(violation.code()).isEqualTo(code));
	}

	@Nested
	@DisplayName("営業を始める")
	class Start {

		@Test
		@DisplayName("カウントダウンの3秒から始まる")
		void startsWithCountdown() {
			GameStateResponse state = service.start(ClockType.MANUAL, 42L);

			assertThat(state.phase()).isEqualTo(Phase.COUNTDOWN);
			assertThat(state.countdownRemainingMs()).isEqualTo(3_000);
		}

		@Test
		@DisplayName("指定した時計の種類とシードを返す")
		void keepsClockAndSeed() {
			GameStateResponse state = service.start(ClockType.MANUAL, 42L);

			assertThat(state.clock()).isEqualTo(ClockType.MANUAL);
			assertThat(state.seed()).isEqualTo(42L);
		}

		@Test
		@DisplayName("時計の種類を省略したら実時間にする")
		void realByDefault() {
			assertThat(service.start(null, 1L).clock()).isEqualTo(ClockType.REAL);
		}

		@Test
		@DisplayName("シードを省略したら、0〜2^53−1 の中からサーバーが選ぶ")
		void chooseSeed() {
			assertThat(service.start(null, null).seed()).isBetween(0L, StartGameRequest.MAX_SEED);
		}

		@Test
		@DisplayName("営業を始めるたびに別の gameId を振る")
		void newIdEachTime() {
			assertThat(service.start(null, 1L).gameId()).isNotEqualTo(service.start(null, 1L).gameId());
		}

		@Test
		@DisplayName("始めた営業は gameId で見つかる")
		void savesGame() {
			String id = service.start(ClockType.MANUAL, 42L).gameId();

			assertThat(repository.findById(id)).isPresent();
		}

		@Test
		@DisplayName("返事の出来事は null")
		void noEventsInResponse() {
			assertThat(service.start(ClockType.MANUAL, 42L).events()).isNull();
		}
	}

	@Nested
	@DisplayName("営業を探す")
	class Find {

		@Test
		@DisplayName("ない営業を取ろうとしたら GameNotFoundException")
		void notFound() {
			assertThatThrownBy(() -> service.get("no-such-game", 0)).isInstanceOf(GameNotFoundException.class);
		}

		@Test
		@DisplayName("ない営業を操作しようとしても GameNotFoundException")
		void notFoundOnOperation() {
			assertThatThrownBy(() -> service.boil("no-such-game", 1)).isInstanceOf(GameNotFoundException.class);
		}

		@Test
		@DisplayName("問い合わせが来るたびに、使われた時刻を記録する")
		void touches() {
			String id = service.start(ClockType.MANUAL, 42L).gameId();
			clock.tick(60_000);

			service.get(id, 0);

			assertThat(repository.findById(id).orElseThrow().lastAccessedAt()).isEqualTo(clock.instant());
		}
	}

	@Nested
	@DisplayName("時間を進める")
	class Time {

		@Test
		@DisplayName("実時間の営業は、状態を取ると前回からの経過時間ぶん進む")
		void realClockCatchesUp() {
			String id = service.start(ClockType.REAL, 42L).gameId();
			clock.tick(1_000);

			assertThat(service.get(id, 0).countdownRemainingMs()).isEqualTo(2_000);
		}

		@Test
		@DisplayName("実時間の営業で操作を断っても、時間は進む")
		void timeAdvancesEvenIfRejected() {
			String id = service.start(ClockType.REAL, 42L).gameId();
			clock.tick(1_500);

			assertViolation(() -> service.boil(id, 1), RuleViolation.Code.NOT_RUNNING);

			assertThat(service.get(id, 0).countdownRemainingMs()).isEqualTo(1_500);
		}

		@Test
		@DisplayName("実時間の営業で2秒あいたら、通信の切断で一時停止する")
		void disconnects() {
			String id = service.start(ClockType.REAL, 42L).gameId();
			clock.tick(2_000);

			GameStateResponse state = service.get(id, 0);

			assertThat(state.phase()).isEqualTo(Phase.PAUSED);
			assertThat(state.pauseReason()).isEqualTo(PauseReason.DISCONNECTED);
		}

		@Test
		@DisplayName("手動の時計の営業は、実時間がたっても進まない")
		void manualClockDoesNotCatchUp() {
			String id = service.start(ClockType.MANUAL, 42L).gameId();
			clock.tick(1_000);

			assertThat(service.get(id, 0).countdownRemainingMs()).isEqualTo(3_000);
		}

		@Test
		@DisplayName("手動の時計の営業は、時間を進める操作で進む")
		void advanceManually() {
			String id = service.start(ClockType.MANUAL, 42L).gameId();

			assertThat(service.advance(id, 1_200).countdownRemainingMs()).isEqualTo(1_800);
		}

		@Test
		@DisplayName("実時間の営業で時間を進める操作をしたら CLOCK_NOT_MANUAL")
		void advanceRealClock() {
			String id = service.start(ClockType.REAL, 42L).gameId();

			assertViolation(() -> service.advance(id, 100), RuleViolation.Code.CLOCK_NOT_MANUAL);
		}
	}

	@Nested
	@DisplayName("来店（受け入れ条件 1・3 は domain のテストで確かめる）")
	class Arrival {

		@Test
		@DisplayName("カウントダウンが終わると、最初の客が席に座る")
		void firstCustomerSitsAfterCountdown() {
			String id = service.start(ClockType.MANUAL, 42L).gameId();

			GameStateResponse state = service.advance(id, 3_000);

			assertThat(state.phase()).isEqualTo(Phase.RUNNING);
			assertThat(state.seats()).filteredOn(seat -> seat.customer() != null).hasSize(1);
		}

		@Test
		@DisplayName("カウントダウン中は、まだ誰も座らない")
		void noCustomerDuringCountdown() {
			String id = service.start(ClockType.MANUAL, 42L).gameId();

			GameStateResponse state = service.advance(id, 2_900);

			assertThat(state.seats()).allMatch(seat -> seat.customer() == null);
		}

		@Test
		@DisplayName("座った客の ID は c1 で、注文にはヤサイ・ニンニク・アブラが必ず入る")
		void firstCustomerHasOrder() {
			String id = service.start(ClockType.MANUAL, 42L).gameId();

			GameStateResponse state = service.advance(id, 3_000);

			var customer = state.seats().stream().filter(seat -> seat.customer() != null).findFirst()
					.orElseThrow().customer();
			assertThat(customer.id()).isEqualTo("c1");
			assertThat(customer.order()).containsKeys(
					Ingredient.YASAI, Ingredient.NINNIKU, Ingredient.ABURA);
		}
	}

	@Nested
	@DisplayName("麺を丼に入れる")
	class Plate {

		/** 席に c1 がいて、ざる1の麺がゆで上がった営業。 */
		private String gameWithReadyNoodle() {
			String id = service.start(ClockType.MANUAL, 42L).gameId();
			service.advance(id, 3_000);
			service.boil(id, 1);
			service.advance(id, 20_000);
			return id;
		}

		@Test
		@DisplayName("丼が客にひも付いた状態を返す")
		void assigns() {
			String id = gameWithReadyNoodle();

			GameStateResponse state = service.plate(id, 1, 2, "c1");

			assertThat(state.bowls().get(1).customerId()).isEqualTo("c1");
		}

		@Test
		@DisplayName("丼の番号が作業台の枠の数を超えたら InvalidRequestException")
		void bowlOutOfRange() {
			String id = gameWithReadyNoodle();

			assertThatThrownBy(() -> service.plate(id, 1, 5, "c1")).isInstanceOf(InvalidRequestException.class);
		}

		@Test
		@DisplayName("客を選ばずに入れ、あとでひも付けると、丼が客にひも付いた状態を返す")
		void assignsLater() {
			String id = gameWithReadyNoodle();
			service.plate(id, 1, 2, null);

			GameStateResponse state = service.assignBowl(id, 2, "c1");

			assertThat(state.bowls().get(1).state()).isEqualTo(BowlState.ASSIGNED);
			assertThat(state.bowls().get(1).customerId()).isEqualTo("c1");
		}

		@Test
		@DisplayName("ひも付ける丼の番号が作業台の枠の数を超えたら、営業を探す前に InvalidRequestException")
		void assignOutOfRange() {
			assertThatThrownBy(() -> service.assignBowl("no-such-game", 5, "c1"))
					.isInstanceOf(InvalidRequestException.class);
		}

		@Test
		@DisplayName("丼の番号の誤りは、営業を探すより先に調べる（ない営業でも 400）")
		void bowlCheckedBeforeGame() {
			assertThatThrownBy(() -> service.plate("no-such-game", 1, 5, "c1"))
					.isInstanceOf(InvalidRequestException.class);
		}
	}

	@Nested
	@DisplayName("状態と出来事")
	class StateAndEvents {

		@Test
		@DisplayName("状態を取ると、番号が since より大きい出来事を返す")
		void eventsSince() {
			String id = service.start(ClockType.MANUAL, 42L).gameId();
			service.advance(id, 3_000);

			assertThat(service.get(id, 0).events()).hasSize(1);
			assertThat(service.get(id, 1).events()).isEmpty();
		}

		@Test
		@DisplayName("操作の返事の出来事は null")
		void operationHasNoEvents() {
			String id = service.start(ClockType.MANUAL, 42L).gameId();

			assertThat(service.advance(id, 3_000).events()).isNull();
		}

		@Test
		@DisplayName("一時停止すると、理由を返す")
		void pause() {
			String id = service.start(ClockType.MANUAL, 42L).gameId();

			assertThat(service.pause(id, PauseReason.MANUAL).pauseReason()).isEqualTo(PauseReason.MANUAL);
		}

		@Test
		@DisplayName("再開すると、カウントダウンに戻る")
		void resume() {
			String id = service.start(ClockType.MANUAL, 42L).gameId();
			service.pause(id, PauseReason.MANUAL);

			assertThat(service.resume(id).phase()).isEqualTo(Phase.COUNTDOWN);
		}

		@Test
		@DisplayName("ゆで始めると、ざるがゆで中になる")
		void boil() {
			String id = service.start(ClockType.MANUAL, 42L).gameId();
			service.advance(id, 3_000);

			assertThat(service.boil(id, 2).zarus().get(1).boilRemainingMs()).isEqualTo(20_000);
		}

		@Test
		@DisplayName("ざるの麺を捨てると、ざるが空になる")
		void discardNoodle() {
			String id = service.start(ClockType.MANUAL, 42L).gameId();
			service.advance(id, 3_000);
			service.boil(id, 2);

			assertThat(service.discardNoodle(id, 2).zarus().get(1).noodleId()).isNull();
		}
	}

	@Nested
	@DisplayName("具材を入れる・直す・外す")
	class PutIngredient {

		/** 丼1に c1 の麺が入った営業。 */
		private String gameWithPlatedBowl() {
			String id = service.start(ClockType.MANUAL, 42L).gameId();
			service.advance(id, 3_000);
			service.boil(id, 1);
			service.advance(id, 20_000);
			service.plate(id, 1, 1, "c1");
			return id;
		}

		@Test
		@DisplayName("丼の中身に具材が入った状態を返す")
		void puts() {
			String id = gameWithPlatedBowl();

			GameStateResponse state = service.putIngredient(id, 1, Ingredient.ABURA, Amount.MASHI);

			assertThat(state.bowls().getFirst().ingredients()).containsEntry(Ingredient.ABURA, Amount.MASHI);
		}

		@Test
		@DisplayName("具材に合わない量は InvalidRequestException")
		void wrongAmount() {
			String id = gameWithPlatedBowl();

			assertThatThrownBy(() -> service.putIngredient(id, 1, Ingredient.CHEESE, Amount.MASHI))
					.isInstanceOf(InvalidRequestException.class);
		}

		@Test
		@DisplayName("トッピングに NASHI は合う量として通す")
		void nashiForTopping() {
			String id = gameWithPlatedBowl();

			GameStateResponse state = service.putIngredient(id, 1, Ingredient.CHEESE, Amount.NASHI);

			assertThat(state.bowls().getFirst().ingredients()).isEmpty();
		}

		@Test
		@DisplayName("丼の番号が作業台の枠の数を超えたら InvalidRequestException")
		void bowlOutOfRange() {
			String id = gameWithPlatedBowl();

			assertThatThrownBy(() -> service.putIngredient(id, 5, Ingredient.YASAI, Amount.FUTSU))
					.isInstanceOf(InvalidRequestException.class);
		}

		@Test
		@DisplayName("量の誤りは、営業を探すより先に調べる（ない営業でも 400）")
		void amountCheckedBeforeGame() {
			assertThatThrownBy(() -> service.putIngredient("no-such-game", 1, Ingredient.KARAME, Amount.FUTSU))
					.isInstanceOf(InvalidRequestException.class);
		}
	}

	@Nested
	@DisplayName("提供する・丼を捨てる")
	class ServeAndDiscard {

		/** 丼1に c1 の麺が入った営業。 */
		private String gameWithPlatedBowl() {
			String id = service.start(ClockType.MANUAL, 42L).gameId();
			service.advance(id, 3_000);
			service.boil(id, 1);
			service.advance(id, 20_000);
			service.plate(id, 1, 1, "c1");
			return id;
		}

		@Test
		@DisplayName("提供すると、客が帰って丼が空になった状態を返す")
		void serve() {
			String id = gameWithPlatedBowl();

			GameStateResponse state = service.serve(id, 1, "c1");

			assertThat(state.seats().getFirst().customer()).isNull();
			assertThat(state.bowls().getFirst().state()).isEqualTo(BowlState.EMPTY);
		}

		@Test
		@DisplayName("提供する丼の番号が作業台の枠の数を超えたら、営業を探す前に InvalidRequestException")
		void serveOutOfRange() {
			assertThatThrownBy(() -> service.serve("no-such-game", 5, "c1")).isInstanceOf(InvalidRequestException.class);
		}

		@Test
		@DisplayName("丼を捨てると、丼が空になった状態を返す")
		void discardBowl() {
			String id = gameWithPlatedBowl();

			GameStateResponse state = service.discardBowl(id, 1);

			assertThat(state.bowls().getFirst().state()).isEqualTo(BowlState.EMPTY);
		}

		@Test
		@DisplayName("捨てる丼の番号が作業台の枠の数を超えたら、営業を探す前に InvalidRequestException")
		void discardOutOfRange() {
			assertThatThrownBy(() -> service.discardBowl("no-such-game", 5)).isInstanceOf(InvalidRequestException.class);
		}
	}
}
