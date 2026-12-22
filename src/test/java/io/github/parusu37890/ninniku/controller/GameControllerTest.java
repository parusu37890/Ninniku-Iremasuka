package io.github.parusu37890.ninniku.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import io.github.parusu37890.ninniku.domain.Amount;
import io.github.parusu37890.ninniku.domain.BowlState;
import io.github.parusu37890.ninniku.domain.ClockType;
import io.github.parusu37890.ninniku.domain.CustomerState;
import io.github.parusu37890.ninniku.domain.EventType;
import io.github.parusu37890.ninniku.domain.Ingredient;
import io.github.parusu37890.ninniku.domain.PauseReason;
import io.github.parusu37890.ninniku.domain.Phase;
import io.github.parusu37890.ninniku.domain.RuleViolation;
import io.github.parusu37890.ninniku.domain.ZaruState;
import io.github.parusu37890.ninniku.dto.response.BowlResponse;
import io.github.parusu37890.ninniku.dto.response.CustomerResponse;
import io.github.parusu37890.ninniku.dto.response.EventResponse;
import io.github.parusu37890.ninniku.dto.response.GameStateResponse;
import io.github.parusu37890.ninniku.dto.response.RulesResponse;
import io.github.parusu37890.ninniku.dto.response.SeatResponse;
import io.github.parusu37890.ninniku.dto.response.ZaruResponse;
import io.github.parusu37890.ninniku.service.GameNotFoundException;
import io.github.parusu37890.ninniku.service.GameService;
import io.github.parusu37890.ninniku.service.InvalidRequestException;

/** 営業の API の入り口（詳細設計 4章・5章）。GameService は Mockito で差し替える。 */
@WebMvcTest(GameController.class)
class GameControllerTest {

	private static final String ID = "5b0d6c1e-3f6a-4d7e-9a51-2c8e0f4b7a90";
	private static final String GAME = "/api/games/" + ID;

	@Autowired
	private MockMvc mvc;

	@MockitoBean
	private GameService gameService;

	/** 中身を問わない状態。Controller が返事にそのまま出すかだけを見る。 */
	static GameStateResponse state() {
		return new GameStateResponse(ID, ClockType.MANUAL, 42L,
				new RulesResponse(20_000, 15_000, 30_000, 15_000),
				Phase.COUNTDOWN, null, 3_000, 0L, 0, 0, 0,
				List.of(), List.of(), List.of(), 0L, null, null);
	}

	@Nested
	@DisplayName("営業を始める")
	class Start {

		@Test
		@DisplayName("201 Created と、Location に営業の URL を返す")
		void created() throws Exception {
			given(gameService.start(ClockType.MANUAL, 42L)).willReturn(state());

			mvc.perform(post("/api/games").contentType(MediaType.APPLICATION_JSON)
					.content("{\"clock\":\"MANUAL\",\"seed\":42}"))
					.andExpect(status().isCreated())
					.andExpect(header().string("Location", "/api/games/" + ID))
					.andExpect(jsonPath("$.gameId").value(ID));
		}

		@Test
		@DisplayName("本文ごと省略したら、時計とシードを決めずに始める")
		void withoutBody() throws Exception {
			given(gameService.start(null, null)).willReturn(state());

			mvc.perform(post("/api/games")).andExpect(status().isCreated());

			verify(gameService).start(null, null);
		}

		@Test
		@DisplayName("返事では、当てはまらない項目も null で残す")
		void keepsNulls() throws Exception {
			given(gameService.start(null, null)).willReturn(state());

			mvc.perform(post("/api/games"))
					.andExpect(jsonPath("$.pauseReason").isEmpty())
					.andExpect(jsonPath("$.events").isEmpty())
					.andExpect(jsonPath("$.result").isEmpty());
		}

		@Test
		@DisplayName("シードが 2^53−1 を超えたら 400 INVALID_REQUEST")
		void seedTooLarge() throws Exception {
			mvc.perform(post("/api/games").contentType(MediaType.APPLICATION_JSON)
					.content("{\"seed\":9007199254740992}"))
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
		}

		@Test
		@DisplayName("知らない時計の種類は 400 INVALID_REQUEST")
		void unknownClock() throws Exception {
			mvc.perform(post("/api/games").contentType(MediaType.APPLICATION_JSON)
					.content("{\"clock\":\"FAST\"}"))
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
		}

		@ParameterizedTest(name = "{0}")
		@ValueSource(longs = { 0L, 9_007_199_254_740_991L })
		@DisplayName("シードは 0 と 2^53−1 の両端も使える")
		void seedLimits(long seed) throws Exception {
			given(gameService.start(null, seed)).willReturn(state());

			mvc.perform(post("/api/games").contentType(MediaType.APPLICATION_JSON).content("{\"seed\":" + seed + "}"))
					.andExpect(status().isCreated());

			verify(gameService).start(null, seed);
		}
	}

	@Nested
	@DisplayName("状態を取る")
	class Get {

		@Test
		@DisplayName("since を省略したら0として問い合わせる")
		void sinceDefaultsToZero() throws Exception {
			given(gameService.get(ID, 0L)).willReturn(state());

			mvc.perform(get(GAME)).andExpect(status().isOk());

			verify(gameService).get(ID, 0L);
		}

		@Test
		@DisplayName("since を渡す")
		void passesSince() throws Exception {
			given(gameService.get(ID, 88L)).willReturn(state());

			mvc.perform(get(GAME).param("since", "88")).andExpect(status().isOk());

			verify(gameService).get(ID, 88L);
		}

		@Test
		@DisplayName("since が負なら 400 INVALID_REQUEST")
		void negativeSince() throws Exception {
			mvc.perform(get(GAME).param("since", "-1"))
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
		}

		@Test
		@DisplayName("営業がなければ 404 GAME_NOT_FOUND")
		void gameNotFound() throws Exception {
			given(gameService.get(anyString(), anyLong())).willThrow(new GameNotFoundException(ID));

			mvc.perform(get(GAME))
					.andExpect(status().isNotFound())
					.andExpect(jsonPath("$.code").value("GAME_NOT_FOUND"))
					.andExpect(jsonPath("$.status").value(404));
		}
	}

	@Nested
	@DisplayName("一時停止・再開・時間を進める")
	class PauseResumeAdvance {

		@Test
		@DisplayName("一時停止の理由を渡す")
		void pause() throws Exception {
			given(gameService.pause(ID, PauseReason.HIDDEN)).willReturn(state());

			mvc.perform(post(GAME + "/pause").contentType(MediaType.APPLICATION_JSON)
					.content("{\"reason\":\"HIDDEN\"}"))
					.andExpect(status().isOk());

			verify(gameService).pause(ID, PauseReason.HIDDEN);
		}

		@Test
		@DisplayName("一時停止の理由に DISCONNECTED を送ったら 400 INVALID_REQUEST")
		void pauseDisconnectedIsInvalid() throws Exception {
			mvc.perform(post(GAME + "/pause").contentType(MediaType.APPLICATION_JSON)
					.content("{\"reason\":\"DISCONNECTED\"}"))
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
		}

		@Test
		@DisplayName("一時停止の理由が欠けていたら 400 INVALID_REQUEST")
		void pauseWithoutReason() throws Exception {
			mvc.perform(post(GAME + "/pause").contentType(MediaType.APPLICATION_JSON).content("{}"))
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.code").value("INVALID_REQUEST"))
					.andExpect(jsonPath("$.detail").value("リクエストの内容が正しくありません（reason）"));
		}

		@Test
		@DisplayName("再開は本文なしで呼べる")
		void resume() throws Exception {
			given(gameService.resume(ID)).willReturn(state());

			mvc.perform(post(GAME + "/resume")).andExpect(status().isOk());

			verify(gameService).resume(ID);
		}

		@Test
		@DisplayName("時間を進めるミリ秒を渡す")
		void advance() throws Exception {
			given(gameService.advance(ID, 230L)).willReturn(state());

			mvc.perform(post(GAME + "/advance").contentType(MediaType.APPLICATION_JSON).content("{\"ms\":230}"))
					.andExpect(status().isOk());

			verify(gameService).advance(ID, 230L);
		}

		@Test
		@DisplayName("進めるミリ秒が0なら 400 INVALID_REQUEST")
		void advanceZero() throws Exception {
			mvc.perform(post(GAME + "/advance").contentType(MediaType.APPLICATION_JSON).content("{\"ms\":0}"))
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
		}

		@Test
		@DisplayName("進めるミリ秒が600000を超えたら 400 INVALID_REQUEST")
		void advanceTooMuch() throws Exception {
			mvc.perform(post(GAME + "/advance").contentType(MediaType.APPLICATION_JSON)
					.content("{\"ms\":600001}"))
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
		}

		@Test
		@DisplayName("実時間の営業で時間を進めたら 409 CLOCK_NOT_MANUAL")
		void clockNotManual() throws Exception {
			given(gameService.advance(anyString(), anyLong()))
					.willThrow(new RuleViolation(RuleViolation.Code.CLOCK_NOT_MANUAL));

			mvc.perform(post(GAME + "/advance").contentType(MediaType.APPLICATION_JSON).content("{\"ms\":100}"))
					.andExpect(status().isConflict())
					.andExpect(jsonPath("$.code").value("CLOCK_NOT_MANUAL"))
					.andExpect(jsonPath("$.detail").value("手動の時計の営業ではありません"));
		}

		@ParameterizedTest(name = "{0}")
		@ValueSource(longs = { 1L, 600_000L })
		@DisplayName("進めるミリ秒は 1 と 600000 の両端も使える")
		void advanceLimits(long ms) throws Exception {
			given(gameService.advance(ID, ms)).willReturn(state());

			mvc.perform(post(GAME + "/advance").contentType(MediaType.APPLICATION_JSON).content("{\"ms\":" + ms + "}"))
					.andExpect(status().isOk());

			verify(gameService).advance(ID, ms);
		}
	}

	@Nested
	@DisplayName("ざる")
	class Zarus {

		@Test
		@DisplayName("ゆで始めるざるの番号を渡す")
		void boil() throws Exception {
			given(gameService.boil(ID, 4)).willReturn(state());

			mvc.perform(post(GAME + "/zarus/4/boil")).andExpect(status().isOk());

			verify(gameService).boil(ID, 4);
		}

		@Test
		@DisplayName("ざるの番号が5なら 400 INVALID_REQUEST")
		void zaruOutOfRange() throws Exception {
			mvc.perform(post(GAME + "/zarus/5/boil"))
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));

			verifyNoInteractions(gameService);
		}

		@Test
		@DisplayName("ざるの番号が数でなければ 400 INVALID_REQUEST")
		void zaruNotNumber() throws Exception {
			mvc.perform(post(GAME + "/zarus/one/boil"))
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
		}

		@Test
		@DisplayName("空いていないざるでゆで始めたら 409 ZARU_IN_USE と、その説明")
		void zaruInUse() throws Exception {
			given(gameService.boil(anyString(), anyInt()))
					.willThrow(new RuleViolation(RuleViolation.Code.ZARU_IN_USE));

			mvc.perform(post(GAME + "/zarus/1/boil"))
					.andExpect(status().isConflict())
					.andExpect(jsonPath("$.type").value("about:blank"))
					.andExpect(jsonPath("$.title").value("Conflict"))
					.andExpect(jsonPath("$.code").value("ZARU_IN_USE"))
					.andExpect(jsonPath("$.detail").value("ざるが空いていません"));
		}

		@Test
		@DisplayName("麺を入れるざると、丼の番号と客の ID を渡す")
		void plate() throws Exception {
			given(gameService.plate(ID, 1, 3, "c18")).willReturn(state());

			mvc.perform(post(GAME + "/zarus/1/plate").contentType(MediaType.APPLICATION_JSON)
					.content("{\"bowl\":3,\"customerId\":\"c18\"}"))
					.andExpect(status().isOk());

			verify(gameService).plate(ID, 1, 3, "c18");
		}

		@Test
		@DisplayName("customerId を省くと、客を選ばずに麺を入れる（null を渡す）")
		void plateWithoutCustomer() throws Exception {
			given(gameService.plate(ID, 1, 3, null)).willReturn(state());

			mvc.perform(post(GAME + "/zarus/1/plate").contentType(MediaType.APPLICATION_JSON)
					.content("{\"bowl\":3}"))
					.andExpect(status().isOk());

			verify(gameService).plate(ID, 1, 3, null);
		}

		@Test
		@DisplayName("客 ID の形でない customerId は 400 INVALID_REQUEST")
		void plateWithBadCustomerId() throws Exception {
			mvc.perform(post(GAME + "/zarus/1/plate").contentType(MediaType.APPLICATION_JSON)
					.content("{\"bowl\":1,\"customerId\":\"18\"}"))
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
		}

		@Test
		@DisplayName("c0 は客 ID の形でないので 400 INVALID_REQUEST")
		void plateWithCustomerZero() throws Exception {
			mvc.perform(post(GAME + "/zarus/1/plate").contentType(MediaType.APPLICATION_JSON)
					.content("{\"bowl\":1,\"customerId\":\"c0\"}"))
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
		}

		@Test
		@DisplayName("丼の番号が欠けていたら 400 INVALID_REQUEST")
		void plateWithoutBowl() throws Exception {
			mvc.perform(post(GAME + "/zarus/1/plate").contentType(MediaType.APPLICATION_JSON)
					.content("{\"customerId\":\"c1\"}"))
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
		}

		@Test
		@DisplayName("丼の番号が0なら 400 INVALID_REQUEST")
		void plateWithBowlZero() throws Exception {
			mvc.perform(post(GAME + "/zarus/1/plate").contentType(MediaType.APPLICATION_JSON)
					.content("{\"bowl\":0,\"customerId\":\"c1\"}"))
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
		}

		@Test
		@DisplayName("ゆで中の麺を入れようとしたら 409 NOT_BOILED と「ゆで時間が足りません」")
		void plateNotBoiled() throws Exception {
			given(gameService.plate(anyString(), anyInt(), anyInt(), anyString()))
					.willThrow(new RuleViolation(RuleViolation.Code.NOT_BOILED));

			mvc.perform(post(GAME + "/zarus/1/plate").contentType(MediaType.APPLICATION_JSON)
					.content("{\"bowl\":1,\"customerId\":\"c1\"}"))
					.andExpect(status().isConflict())
					.andExpect(jsonPath("$.code").value("NOT_BOILED"))
					.andExpect(jsonPath("$.detail").value("ゆで時間が足りません"));
		}

		@Test
		@DisplayName("ざるの麺を捨てる番号を渡す")
		void discardNoodle() throws Exception {
			given(gameService.discardNoodle(ID, 2)).willReturn(state());

			mvc.perform(delete(GAME + "/zarus/2")).andExpect(status().isOk());

			verify(gameService).discardNoodle(ID, 2);
		}
	}

	@Nested
	@DisplayName("丼")
	class Bowls {

		@Test
		@DisplayName("具材は URL の大文字の名前と、本文の量を渡す")
		void putIngredient() throws Exception {
			given(gameService.putIngredient(ID, 2, Ingredient.ABURA, Amount.SUKUNAME)).willReturn(state());

			mvc.perform(put(GAME + "/bowls/2/ingredients/ABURA").contentType(MediaType.APPLICATION_JSON)
					.content("{\"amount\":\"SUKUNAME\"}"))
					.andExpect(status().isOk());

			verify(gameService).putIngredient(ID, 2, Ingredient.ABURA, Amount.SUKUNAME);
		}

		@Test
		@DisplayName("NASHI も量として渡せる")
		void removeIngredient() throws Exception {
			given(gameService.putIngredient(ID, 1, Ingredient.UZURA, Amount.NASHI)).willReturn(state());

			mvc.perform(put(GAME + "/bowls/1/ingredients/UZURA").contentType(MediaType.APPLICATION_JSON)
					.content("{\"amount\":\"NASHI\"}"))
					.andExpect(status().isOk());

			verify(gameService).putIngredient(ID, 1, Ingredient.UZURA, Amount.NASHI);
		}

		@Test
		@DisplayName("知らない具材名は 400 INVALID_REQUEST")
		void unknownIngredient() throws Exception {
			mvc.perform(put(GAME + "/bowls/1/ingredients/MENMA").contentType(MediaType.APPLICATION_JSON)
					.content("{\"amount\":\"ARI\"}"))
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));

			verifyNoInteractions(gameService);
		}

		@Test
		@DisplayName("小文字の具材名は 400 INVALID_REQUEST")
		void lowerCaseIngredient() throws Exception {
			mvc.perform(put(GAME + "/bowls/1/ingredients/yasai").contentType(MediaType.APPLICATION_JSON)
					.content("{\"amount\":\"FUTSU\"}"))
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
		}

		@Test
		@DisplayName("量が欠けていたら 400 INVALID_REQUEST")
		void missingAmount() throws Exception {
			mvc.perform(put(GAME + "/bowls/1/ingredients/YASAI").contentType(MediaType.APPLICATION_JSON)
					.content("{}"))
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
		}

		@Test
		@DisplayName("提供する丼の番号と客の ID を渡す")
		void serve() throws Exception {
			given(gameService.serve(ID, 2, "c7")).willReturn(state());

			mvc.perform(post(GAME + "/bowls/2/serve").contentType(MediaType.APPLICATION_JSON)
					.content("{\"customerId\":\"c7\"}"))
					.andExpect(status().isOk());

			verify(gameService).serve(ID, 2, "c7");
		}

		@Test
		@DisplayName("丼を客にひも付ける番号と客の ID を渡す")
		void assignBowl() throws Exception {
			given(gameService.assignBowl(ID, 2, "c7")).willReturn(state());

			mvc.perform(post(GAME + "/bowls/2/assign").contentType(MediaType.APPLICATION_JSON)
					.content("{\"customerId\":\"c7\"}"))
					.andExpect(status().isOk());

			verify(gameService).assignBowl(ID, 2, "c7");
		}

		@Test
		@DisplayName("ひも付ける客の ID が欠けていたら 400 INVALID_REQUEST")
		void assignWithoutCustomer() throws Exception {
			mvc.perform(post(GAME + "/bowls/2/assign").contentType(MediaType.APPLICATION_JSON).content("{}"))
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
		}

		@Test
		@DisplayName("客が決まっている丼をひも付けたら 409 BOWL_ASSIGNED と「その丼はもうお客さんが決まっています」")
		void assignAssigned() throws Exception {
			given(gameService.assignBowl(anyString(), anyInt(), anyString()))
					.willThrow(new RuleViolation(RuleViolation.Code.BOWL_ASSIGNED));

			mvc.perform(post(GAME + "/bowls/1/assign").contentType(MediaType.APPLICATION_JSON)
					.content("{\"customerId\":\"c1\"}"))
					.andExpect(status().isConflict())
					.andExpect(jsonPath("$.code").value("BOWL_ASSIGNED"))
					.andExpect(jsonPath("$.detail").value("その丼はもうお客さんが決まっています"));
		}

		@Test
		@DisplayName("客なしの丼を提供したら 409 NO_CUSTOMER と「先にお客さんを選んでください」")
		void serveNoCustomer() throws Exception {
			given(gameService.serve(anyString(), anyInt(), anyString()))
					.willThrow(new RuleViolation(RuleViolation.Code.NO_CUSTOMER));

			mvc.perform(post(GAME + "/bowls/1/serve").contentType(MediaType.APPLICATION_JSON)
					.content("{\"customerId\":\"c1\"}"))
					.andExpect(status().isConflict())
					.andExpect(jsonPath("$.code").value("NO_CUSTOMER"))
					.andExpect(jsonPath("$.detail").value("先にお客さんを選んでください"));
		}

		@Test
		@DisplayName("提供する客の ID が欠けていたら 400 INVALID_REQUEST")
		void serveWithoutCustomer() throws Exception {
			mvc.perform(post(GAME + "/bowls/2/serve").contentType(MediaType.APPLICATION_JSON).content("{}"))
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
		}

		@Test
		@DisplayName("席にいない客へ出したら 409 CUSTOMER_NOT_SEATED と「そのお客さんはもういません」")
		void serveNotSeated() throws Exception {
			given(gameService.serve(anyString(), anyInt(), anyString()))
					.willThrow(new RuleViolation(RuleViolation.Code.CUSTOMER_NOT_SEATED));

			mvc.perform(post(GAME + "/bowls/1/serve").contentType(MediaType.APPLICATION_JSON)
					.content("{\"customerId\":\"c1\"}"))
					.andExpect(status().isConflict())
					.andExpect(jsonPath("$.code").value("CUSTOMER_NOT_SEATED"))
					.andExpect(jsonPath("$.detail").value("そのお客さんはもういません"));
		}

		@Test
		@DisplayName("捨てる丼の番号を渡す")
		void discardBowl() throws Exception {
			given(gameService.discardBowl(ID, 3)).willReturn(state());

			mvc.perform(delete(GAME + "/bowls/3")).andExpect(status().isOk());

			verify(gameService).discardBowl(ID, 3);
		}

		@Test
		@DisplayName("捨てる丼の番号が0なら 400 INVALID_REQUEST")
		void discardBowlZero() throws Exception {
			mvc.perform(delete(GAME + "/bowls/0"))
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
		}

		@Test
		@DisplayName("麺が入っていない丼に入れたら 409 NO_NOODLES と「丼に麺が入っていません」")
		void noNoodles() throws Exception {
			given(gameService.putIngredient(anyString(), anyInt(), any(), any()))
					.willThrow(new RuleViolation(RuleViolation.Code.NO_NOODLES));

			mvc.perform(put(GAME + "/bowls/1/ingredients/YASAI").contentType(MediaType.APPLICATION_JSON)
					.content("{\"amount\":\"FUTSU\"}"))
					.andExpect(status().isConflict())
					.andExpect(jsonPath("$.code").value("NO_NOODLES"))
					.andExpect(jsonPath("$.detail").value("丼に麺が入っていません"));
		}
	}

	@Nested
	@DisplayName("Spring MVC 自身のエラー")
	class MvcErrors {

		@Test
		@DisplayName("存在しない URL は 404 NOT_FOUND")
		void unknownUrl() throws Exception {
			mvc.perform(get("/api/unknown"))
					.andExpect(status().isNotFound())
					.andExpect(jsonPath("$.code").value("NOT_FOUND"));
		}

		@Test
		@DisplayName("存在しない URL は POST でも 404 NOT_FOUND")
		void unknownUrlWithPost() throws Exception {
			mvc.perform(post("/api/unknown"))
					.andExpect(status().isNotFound())
					.andExpect(jsonPath("$.code").value("NOT_FOUND"));
		}

		@Test
		@DisplayName("URL に合わないメソッドは 405 METHOD_NOT_ALLOWED")
		void wrongMethod() throws Exception {
			mvc.perform(get(GAME + "/pause"))
					.andExpect(status().isMethodNotAllowed())
					.andExpect(jsonPath("$.code").value("METHOD_NOT_ALLOWED"));
		}

		@Test
		@DisplayName("本文が JSON でなければ 415 UNSUPPORTED_MEDIA_TYPE")
		void notJson() throws Exception {
			mvc.perform(post(GAME + "/pause").contentType(MediaType.TEXT_PLAIN).content("MANUAL"))
					.andExpect(status().isUnsupportedMediaType())
					.andExpect(jsonPath("$.code").value("UNSUPPORTED_MEDIA_TYPE"));
		}

		@Test
		@DisplayName("JSON の書き方が誤っていたら 400 INVALID_REQUEST")
		void brokenJson() throws Exception {
			mvc.perform(post(GAME + "/pause").contentType(MediaType.APPLICATION_JSON).content("{\"reason\":"))
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
		}

		@Test
		@DisplayName("思いがけない例外は 500 INTERNAL_ERROR で、中身を detail に書かない")
		void unexpected() throws Exception {
			given(gameService.resume(any())).willThrow(new IllegalStateException("秘密の中身"));

			mvc.perform(post(GAME + "/resume"))
					.andExpect(status().isInternalServerError())
					.andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
					.andExpect(jsonPath("$.detail").value("サーバーで問題が起きました"));
		}

		@Test
		@DisplayName("GameService が入力の誤りとしたら 400 INVALID_REQUEST")
		void invalidFromService() throws Exception {
			given(gameService.resume(any())).willThrow(new InvalidRequestException("bowl"));

			mvc.perform(post(GAME + "/resume"))
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
		}

		@Test
		@DisplayName("URL の誤り（404）は、本文の書き方（415）より先に調べる")
		void urlBeforeMediaType() throws Exception {
			mvc.perform(post(GAME + "/unknown").contentType(MediaType.TEXT_PLAIN).content("x"))
					.andExpect(status().isNotFound())
					.andExpect(jsonPath("$.code").value("NOT_FOUND"));
		}

		@Test
		@DisplayName("メソッドの誤り（405）は、本文の書き方（415）より先に調べる")
		void methodBeforeMediaType() throws Exception {
			mvc.perform(put(GAME + "/pause").contentType(MediaType.TEXT_PLAIN).content("x"))
					.andExpect(status().isMethodNotAllowed())
					.andExpect(jsonPath("$.code").value("METHOD_NOT_ALLOWED"));
		}
	}

	/** 書き方の誤り（詳細設計 5.3 の 400）。営業を探す前に断るので、GameService は呼ばれない（5.2）。 */
	@Nested
	@DisplayName("入力の誤り")
	class InvalidInput {

		@ParameterizedTest(name = "{0} {1} {2}")
		@CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
				# 営業を始める
				POST   |                             | {"seed":-1}
				POST   |                             | {"seed":"abc"}
				POST   |                             | {"seed":1.5}
				POST   |                             | {"clock":"manual"}
				POST   |                             | {"clock":1}
				# 状態を取る
				GET    | /ID?since=abc               |
				# 一時停止
				POST   | /ID/pause                   |
				POST   | /ID/pause                   | {"reason":null}
				POST   | /ID/pause                   | {"reason":"SLEEP"}
				POST   | /ID/pause                   | {"reason":0}
				# 時間を進める
				POST   | /ID/advance                 |
				POST   | /ID/advance                 | {}
				POST   | /ID/advance                 | {"ms":-100}
				POST   | /ID/advance                 | {"ms":100.5}
				# ざる
				POST   | /ID/zarus/0/boil            |
				DELETE | /ID/zarus/0                 |
				DELETE | /ID/zarus/5                 |
				POST   | /ID/zarus/0/plate           | {"bowl":1}
				POST   | /ID/zarus/5/plate           | {"bowl":1}
				POST   | /ID/zarus/1/plate           |
				POST   | /ID/zarus/1/plate           | {"bowl":1.9}
				POST   | /ID/zarus/1/plate           | {"bowl":1,"customerId":""}
				POST   | /ID/zarus/1/plate           | {"bowl":1,"customerId":"C1"}
				# 具材
				PUT    | /ID/bowls/0/ingredients/YASAI | {"amount":"MASHI"}
				PUT    | /ID/bowls/x/ingredients/YASAI | {"amount":"MASHI"}
				PUT    | /ID/bowls/1/ingredients/0     | {"amount":"MASHI"}
				PUT    | /ID/bowls/1/ingredients/YASAI |
				PUT    | /ID/bowls/1/ingredients/YASAI | {"amount":"OOMORI"}
				PUT    | /ID/bowls/1/ingredients/YASAI | {"amount":2}
				# ひも付ける・提供する・捨てる
				POST   | /ID/bowls/0/assign          | {"customerId":"c1"}
				POST   | /ID/bowls/1/assign          | {"customerId":"c0"}
				POST   | /ID/bowls/1/assign          |
				POST   | /ID/bowls/0/serve           | {"customerId":"c1"}
				POST   | /ID/bowls/1/serve           | {"customerId":"1"}
				POST   | /ID/bowls/1/serve           | {"customerId":null}
				POST   | /ID/bowls/1/serve           |
				DELETE | /ID/bowls/x                 |
				""")
		@DisplayName("400 INVALID_REQUEST で断り、GameService を呼ばない")
		void invalid(String method, String path, String body) throws Exception {
			String url = "/api/games" + (path == null ? "" : path.replace("ID", ID));
			MockHttpServletRequestBuilder request = request(HttpMethod.valueOf(method), url)
					.contentType(MediaType.APPLICATION_JSON);
			if (body != null) {
				request.content(body);
			}

			mvc.perform(request)
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));

			verifyNoInteractions(gameService);
		}
	}

	@Nested
	@DisplayName("ルール違反（409）")
	class Conflicts {

		/** 詳細設計 5.3 の表のとおり。画面が detail をそのまま出すので、文も確かめる。 */
		@ParameterizedTest(name = "{0}")
		@CsvSource({
				"NOT_RUNNING, 一時停止中です",
				"GAME_OVER, 営業は終わりました",
				"CLOCK_NOT_MANUAL, 手動の時計の営業ではありません",
				"ZARU_IN_USE, ざるが空いていません",
				"ZARU_EMPTY, ざるに麺がありません",
				"NOT_BOILED, ゆで時間が足りません",
				"BOWL_IN_USE, 丼にもう麺が入っています",
				"NO_NOODLES, 丼に麺が入っていません",
				"NO_CUSTOMER, 先にお客さんを選んでください",
				"BOWL_ASSIGNED, その丼はもうお客さんが決まっています",
				"CUSTOMER_NOT_SEATED, そのお客さんはもういません",
				"ALREADY_HAS_BOWL, そのお客さんの丼はもうあります" })
		@DisplayName("コードと説明の文が、設計書の表と同じ")
		void codeAndDetail(String code, String detail) throws Exception {
			given(gameService.resume(ID)).willThrow(new RuleViolation(RuleViolation.Code.valueOf(code)));

			mvc.perform(post(GAME + "/resume"))
					.andExpect(status().isConflict())
					.andExpect(jsonPath("$.code").value(code))
					.andExpect(jsonPath("$.detail").value(detail));
		}

		@Test
		@DisplayName("設計書の表にないコードはない")
		void noUnlistedCode() {
			assertThat(RuleViolation.Code.values()).hasSize(12);
		}
	}

	@Nested
	@DisplayName("返事の形")
	class Shape {

		@Test
		@DisplayName("エラーは application/problem+json で、決めた5つの項目だけを持つ（状態は入れない）")
		void problemDetails() throws Exception {
			given(gameService.boil(ID, 1)).willThrow(new RuleViolation(RuleViolation.Code.ZARU_IN_USE));

			mvc.perform(post(GAME + "/zarus/1/boil"))
					.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
					.andExpect(content().json("""
							{"type": "about:blank", "title": "Conflict", "status": 409,
							 "detail": "ざるが空いていません", "code": "ZARU_IN_USE"}
							""", JsonCompareMode.STRICT));
		}

		@Test
		@DisplayName("状態は、設計書 3.8 の例と同じ JSON になる（null の項目も省かない）")
		void stateJson() throws Exception {
			Map<Ingredient, Amount> order = new EnumMap<>(Map.of(
					Ingredient.YASAI, Amount.MASHI, Ingredient.NINNIKU, Amount.FUTSU,
					Ingredient.ABURA, Amount.SUKUNAME, Ingredient.KARAME, Amount.ARI, Ingredient.CHEESE, Amount.ARI));
			Map<Ingredient, Amount> inBowl = new EnumMap<>(Map.of(
					Ingredient.YASAI, Amount.MASHI, Ingredient.NINNIKU, Amount.MASHI,
					Ingredient.KARAME, Amount.ARI, Ingredient.TAMANEGI, Amount.ARI));
			given(gameService.get(ID, 87L)).willReturn(new GameStateResponse(ID, ClockType.REAL, 42L,
					new RulesResponse(20_000, 15_000, 30_000, 15_000), Phase.RUNNING, null, null, 241_300L, 1_240, 13, 1,
					List.of(new SeatResponse(1, new CustomerResponse("c18", CustomerState.WAITING, order, 55_800, 41_900)),
							new SeatResponse(5, null)),
					List.of(new ZaruResponse(1, ZaruState.BOILING, "n21", 12_000, null),
							new ZaruResponse(3, ZaruState.SOGGY, "n19", null, 17_000)),
					List.of(new BowlResponse(1, BowlState.ASSIGNED, "n20", "c18", inBowl),
							new BowlResponse(3, BowlState.EMPTY, null, null, Map.of())),
					88L,
					List.of(new EventResponse(88, 241_300L, EventType.NOODLE_SOGGY_PENALTY, -5, null, "n19", 3, null, null,
							null)),
					null));

			mvc.perform(get(GAME).param("since", "87")).andExpect(content().json("""
					{
					  "gameId": "5b0d6c1e-3f6a-4d7e-9a51-2c8e0f4b7a90",
					  "clock": "REAL",
					  "seed": 42,
					  "rules": {"boilMs": 20000, "soggyGraceMs": 15000, "autoDiscardMs": 30000, "leaveAfterOverdueMs": 15000},
					  "phase": "RUNNING",
					  "pauseReason": null,
					  "countdownRemainingMs": null,
					  "gameTimeMs": 241300,
					  "score": 1240,
					  "servedCount": 13,
					  "outs": 1,
					  "seats": [
					    {"no": 1, "customer": {"id": "c18", "state": "WAITING",
					      "order": {"YASAI": "MASHI", "NINNIKU": "FUTSU", "ABURA": "SUKUNAME", "KARAME": "ARI", "CHEESE": "ARI"},
					      "deadlineMs": 55800, "deadlineRemainingMs": 41900}},
					    {"no": 5, "customer": null}
					  ],
					  "zarus": [
					    {"no": 1, "state": "BOILING", "noodleId": "n21", "boilRemainingMs": 12000, "boiledElapsedMs": null},
					    {"no": 3, "state": "SOGGY", "noodleId": "n19", "boilRemainingMs": null, "boiledElapsedMs": 17000}
					  ],
					  "bowls": [
					    {"no": 1, "state": "ASSIGNED", "noodleId": "n20", "customerId": "c18",
					      "ingredients": {"YASAI": "MASHI", "NINNIKU": "MASHI", "KARAME": "ARI", "TAMANEGI": "ARI"}},
					    {"no": 3, "state": "EMPTY", "noodleId": null, "customerId": null, "ingredients": {}}
					  ],
					  "lastEventSeq": 88,
					  "events": [
					    {"seq": 88, "gameTimeMs": 241300, "type": "NOODLE_SOGGY_PENALTY", "points": -5,
					      "customerId": null, "noodleId": "n19", "zaru": 3, "bowl": null, "seat": null, "reason": null}
					  ],
					  "result": null
					}
					""", JsonCompareMode.STRICT));
		}
	}
}
