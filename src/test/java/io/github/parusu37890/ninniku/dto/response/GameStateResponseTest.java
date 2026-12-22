package io.github.parusu37890.ninniku.dto.response;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.entry;

import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import io.github.parusu37890.ninniku.domain.ClockType;
import io.github.parusu37890.ninniku.domain.Game;
import io.github.parusu37890.ninniku.domain.GameSession;
import io.github.parusu37890.ninniku.domain.MutableClock;
import io.github.parusu37890.ninniku.domain.RandomCustomerSource;
import io.github.parusu37890.ninniku.domain.TestRules;
import io.github.parusu37890.ninniku.domain.TimeKeeper;

/** domain の状態を、返す形（詳細設計 3章）に写す。 */
class GameStateResponseTest {

	private final Game game = new Game(TestRules.defaults(), new RandomCustomerSource(TestRules.defaults(), 42));
	private final GameSession session = new GameSession("g1", 42, game,
			new TimeKeeper(ClockType.MANUAL, new MutableClock(), TestRules.defaults()), Instant.EPOCH);

	@Test
	@DisplayName("画面が使う調整値を写す")
	void rules() {
		assertThat(GameStateResponse.of(session, null).rules())
				.isEqualTo(new RulesResponse(20_000, 15_000, 30_000, 15_000));
	}

	@Test
	@DisplayName("カウントダウン中だけ、カウントダウンの残りを入れる")
	void countdownOnlyDuringCountdown() {
		assertThat(GameStateResponse.of(session, null).countdownRemainingMs()).isEqualTo(3_000);

		game.advance(3_000);

		assertThat(GameStateResponse.of(session, null).countdownRemainingMs()).isNull();
	}

	@Test
	@DisplayName("席・ざる・丼は固定長で、番号順に並ぶ")
	void fixedLengthArrays() {
		GameStateResponse state = GameStateResponse.of(session, null);

		assertThat(state.seats()).extracting(SeatResponse::no).containsExactly(1, 2, 3, 4, 5, 6);
		assertThat(state.zarus()).extracting(ZaruResponse::no).containsExactly(1, 2, 3, 4);
		assertThat(state.bowls()).extracting(BowlResponse::no).containsExactly(1, 2, 3, 4);
	}

	@Test
	@DisplayName("空のざるは、ゆでの残りもゆで上がってからの時間も null")
	void emptyZaruHasNulls() {
		ZaruResponse zaru = GameStateResponse.of(session, null).zarus().getFirst();

		assertThat(zaru.boilRemainingMs()).isNull();
		assertThat(zaru.boiledElapsedMs()).isNull();
	}

	@Test
	@DisplayName("ゆで中のざるは、ゆで上がってからの時間が null")
	void boilingZaru() {
		game.advance(3_000);
		game.boil(1);

		ZaruResponse zaru = GameStateResponse.of(session, null).zarus().getFirst();

		assertThat(zaru.boilRemainingMs()).isEqualTo(20_000);
		assertThat(zaru.boiledElapsedMs()).isNull();
	}

	@Test
	@DisplayName("ゆで上がったざるは、ゆでの残りが null")
	void readyZaru() {
		game.advance(3_000);
		game.boil(1);
		game.advance(20_000);

		ZaruResponse zaru = GameStateResponse.of(session, null).zarus().getFirst();

		assertThat(zaru.boilRemainingMs()).isNull();
		assertThat(zaru.boiledElapsedMs()).isZero();
	}

	@Test
	@DisplayName("営業が終わる前は、結果が null")
	void noResultBeforeGameOver() {
		assertThat(GameStateResponse.of(session, null).result()).isNull();
	}

	@Test
	@DisplayName("出来事を渡したら写し、null なら null のまま")
	void events() {
		game.advance(3_000);

		assertThat(GameStateResponse.of(session, game.eventsSince(0)).events()).hasSize(1);
		assertThat(GameStateResponse.of(session, null).events()).isNull();
		assertThat(GameStateResponse.of(session, List.of()).events()).isEmpty();
	}

	@Test
	@DisplayName("終わったら、失点の理由とアウトの回数を、0回の項目も入れて写す")
	void resultAfterGameOver() {
		game.advance(3_000 + 600_000);

		ResultResponse result = GameStateResponse.of(session, null).result();

		assertThat(result.baseTotal()).isZero();
		assertThat(result.penalties()).containsExactly(
				entry("NOODLE_SOGGY", new ResultResponse.PenaltyResponse(0, 0)),
				entry("SERVE_WRONG", new ResultResponse.PenaltyResponse(0, 0)));
		assertThat(result.outs()).containsExactly(entry("DEADLINE", 3));
	}
}
