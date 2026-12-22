package io.github.parusu37890.ninniku.controller;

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
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import io.github.parusu37890.ninniku.domain.Amount;
import io.github.parusu37890.ninniku.domain.ClockType;
import io.github.parusu37890.ninniku.domain.Ingredient;
import io.github.parusu37890.ninniku.domain.PauseReason;
import io.github.parusu37890.ninniku.domain.Phase;
import io.github.parusu37890.ninniku.domain.RuleViolation;
import io.github.parusu37890.ninniku.dto.response.GameStateResponse;
import io.github.parusu37890.ninniku.dto.response.RulesResponse;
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
	}
}
