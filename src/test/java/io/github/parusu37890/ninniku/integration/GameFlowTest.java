package io.github.parusu37890.ninniku.integration;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

import io.github.parusu37890.ninniku.integration.HttpGame.Reply;

/**
 * 結合テスト（詳細設計 10.1 の IT）。差し替えなしの全部をつなげ、営業の流れとエラーの返事を HTTP から確かめる。
 * 正しく1杯出すまでの流れは ServeOneBowlTest にある。
 */
@SpringBootTest
@AutoConfigureMockMvc
class GameFlowTest {

	private static final String NO_GAME = "/api/games/00000000-0000-0000-0000-000000000000";

	@Autowired
	private MockMvc mvc;

	/** ざる1の麺がゆで上がり、最初の客 c1 が座っている営業。 */
	private HttpGame gameWithReadyNoodle() throws Exception {
		HttpGame game = HttpGame.running(mvc, 42);
		game.boil(1);
		game.advance(20_000);
		return game;
	}

	private static void assertProblem(Reply reply, int status, String code) {
		assertThat(reply.status()).as(reply.text()).isEqualTo(status);
		assertThat(reply.<String>read("$.code")).isEqualTo(code);
		assertThat(reply.<Integer>read("$.status")).isEqualTo(status);
	}

	@Nested
	@DisplayName("営業の流れ")
	class Flow {

		@Test
		@DisplayName("客を選ばずに麺を入れ、あとでひも付けて出しても100点になる")
		void assignLater() throws Exception {
			HttpGame game = gameWithReadyNoodle();

			assertThat(game.plate(1, 2, null).<String>read("$.bowls[1].state")).isEqualTo("UNASSIGNED");
			assertThat(game.assign(2, "c1").<String>read("$.bowls[1].customerId")).isEqualTo("c1");
			game.fillAsOrdered(2, "c1");
			Reply served = game.serve(2, "c1");

			assertThat(served.<Integer>read("$.score")).isEqualTo(100);
			assertThat(served.<Integer>read("$.servedCount")).isEqualTo(1);
		}

		@Test
		@DisplayName("間違えて出すと−50点で、客は帰り、提供杯数もアウトも増えない")
		void wrongServe() throws Exception {
			HttpGame game = gameWithReadyNoodle();
			game.plate(1, 1, "c1");

			Reply served = game.serve(1, "c1");

			assertThat(served.status()).isEqualTo(200);
			assertThat(served.<Integer>read("$.score")).isEqualTo(-50);
			assertThat(served.<Integer>read("$.servedCount")).isZero();
			assertThat(served.<Integer>read("$.outs")).isZero();
			assertThat(game.seated()).doesNotContain("c1");
			assertThat(game.get(0).<List<String>>read("$.events[?(@.type == 'SERVE_WRONG')].customerId"))
					.containsExactly("c1");
		}

		@Test
		@DisplayName("3アウトで終わると結果が入り、内訳の合計がスコアと合う（受け入れ条件 12）")
		void threeOuts() throws Exception {
			HttpGame game = gameWithReadyNoodle();
			game.plate(1, 1, "c1");
			game.fillAsOrdered(1, "c1");
			game.serve(1, "c1");
			game.boil(2);
			game.advance(20_000 + 17_000);
			String next = game.seated().getFirst();
			game.plate(2, 1, next);
			game.serve(1, next);

			Reply over = game.advance(600_000);

			assertThat(over.<String>read("$.phase")).isEqualTo("GAME_OVER");
			assertThat(over.<Integer>read("$.outs")).isEqualTo(3);
			assertThat(over.<Integer>read("$.result.outs.DEADLINE")).isEqualTo(3);
			assertThat(over.<Integer>read("$.result.baseTotal")).isEqualTo(100);
			assertThat(over.<Integer>read("$.result.penalties.NOODLE_SOGGY.points")).isEqualTo(-10);
			assertThat(over.<Integer>read("$.result.penalties.SERVE_WRONG.points")).isEqualTo(-50);
			assertThat(over.<Integer>read("$.score")).isEqualTo(40);
		}

		@Test
		@DisplayName("終わった営業は、状態は取れるが操作は 409 GAME_OVER")
		void operationsAfterGameOver() throws Exception {
			HttpGame game = HttpGame.running(mvc, 42);
			game.advance(600_000);

			assertThat(game.get(0).status()).isEqualTo(200);
			assertProblem(game.boil(1), 409, "GAME_OVER");
			assertProblem(game.call("POST", "/resume", null), 409, "GAME_OVER");
		}

		@Test
		@DisplayName("一時停止中は時間が進まず、再開すると3秒のカウントダウンから続く")
		void pauseAndResume() throws Exception {
			HttpGame game = gameWithReadyNoodle();
			game.call("POST", "/pause", "{\"reason\":\"HIDDEN\"}");
			assertProblem(game.plate(1, 1, "c1"), 409, "NOT_RUNNING");

			Reply paused = game.advance(60_000);
			assertThat(paused.<String>read("$.pauseReason")).isEqualTo("HIDDEN");
			assertThat(paused.<Integer>read("$.gameTimeMs")).isEqualTo(20_000);

			Reply resumed = game.call("POST", "/resume", null);
			assertThat(resumed.<String>read("$.phase")).isEqualTo("COUNTDOWN");
			assertThat(resumed.<Integer>read("$.countdownRemainingMs")).isEqualTo(3_000);
			assertThat(game.advance(3_100).<Integer>read("$.gameTimeMs")).isEqualTo(20_100);
		}

		@Test
		@DisplayName("出来事は「状態を取る」で since より後だけを返し、操作の返事では null")
		void eventsSince() throws Exception {
			HttpGame game = gameWithReadyNoodle();
			int last = game.get(0).read("$.lastEventSeq");

			Reply discarded = game.call("DELETE", "/zarus/1", null);

			assertThat(discarded.<Object>read("$.events")).isNull();
			assertThat(game.get(last).<List<String>>read("$.events[*].type")).containsExactly("NOODLE_DISCARDED");
		}
	}

	@Nested
	@DisplayName("エラーの返事")
	class Errors {

		@Test
		@DisplayName("営業がなければ 404 GAME_NOT_FOUND")
		void gameNotFound() throws Exception {
			assertProblem(HttpGame.send(mvc, "GET", NO_GAME, null), 404, "GAME_NOT_FOUND");
			assertProblem(HttpGame.send(mvc, "POST", NO_GAME + "/zarus/1/boil", null), 404, "GAME_NOT_FOUND");
		}

		@Test
		@DisplayName("営業がなくても、書き方の誤り（400）を先に返す")
		void invalidBeforeNotFound() throws Exception {
			assertProblem(HttpGame.send(mvc, "DELETE", NO_GAME + "/bowls/5", null), 400, "INVALID_REQUEST");
			assertProblem(HttpGame.send(mvc, "PUT", NO_GAME + "/bowls/1/ingredients/CHEESE", "{\"amount\":\"MASHI\"}"), 400,
					"INVALID_REQUEST");
			assertProblem(HttpGame.send(mvc, "PUT", NO_GAME + "/bowls/1/ingredients/YASAI", "{\"amount\":\"ARI\"}"), 400,
					"INVALID_REQUEST");
		}

		@Test
		@DisplayName("ゆで中の麺を入れると 409 NOT_BOILED と「ゆで時間が足りません」（受け入れ条件 17）")
		void notBoiled() throws Exception {
			HttpGame game = HttpGame.running(mvc, 42);
			game.boil(1);

			Reply reply = game.plate(1, 1, "c1");

			assertProblem(reply, 409, "NOT_BOILED");
			assertThat(reply.<String>read("$.detail")).isEqualTo("ゆで時間が足りません");
		}

		@Test
		@DisplayName("実時間の営業で時間を進めると、一時停止中でも CLOCK_NOT_MANUAL")
		void clockCheckedBeforePhase() throws Exception {
			HttpGame game = HttpGame.start(mvc, "{\"clock\":\"REAL\"}");
			game.call("POST", "/pause", "{\"reason\":\"MANUAL\"}");

			assertProblem(game.advance(1_000), 409, "CLOCK_NOT_MANUAL");
		}

		@Test
		@DisplayName("断られた操作では、状態が変わらない")
		void rejectedOperationChangesNothing() throws Exception {
			HttpGame game = gameWithReadyNoodle();
			String before = game.get(0).text();

			assertProblem(game.plate(1, 1, "c99"), 409, "CUSTOMER_NOT_SEATED");
			assertProblem(game.serve(1, "c1"), 409, "NO_NOODLES");

			assertThat(game.get(0).text()).isEqualTo(before);
		}
	}

	@Test
	@DisplayName("何もしないで成功を返す操作（詳細設計 5.4）は、200 で状態を変えない")
	void noOperationSucceeds() throws Exception {
		HttpGame game = gameWithReadyNoodle();
		game.plate(1, 1, "c1");
		String before = game.get(0).text();

		assertThat(List.of(
				game.put(1, "KARAME", "NASHI").status(),
				game.call("DELETE", "/bowls/2", null).status(),
				game.call("DELETE", "/zarus/1", null).status(),
				game.call("POST", "/resume", null).status())).containsOnly(200);
		assertThat(game.get(0).text()).isEqualTo(before);

		game.call("POST", "/pause", "{\"reason\":\"MANUAL\"}");
		assertThat(game.call("POST", "/pause", "{\"reason\":\"HIDDEN\"}").<String>read("$.pauseReason")).isEqualTo("MANUAL");
	}
}
