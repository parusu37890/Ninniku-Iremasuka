package io.github.parusu37890.ninniku.integration;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.jayway.jsonpath.JsonPath;

/**
 * 結合テスト（詳細設計 10.1 の IT）。Controller から Service、Repository、domain までをつなげ、
 * 営業を始めて1杯出すまでを HTTP から確かめる（受け入れ条件 16 の流れ）。
 */
@SpringBootTest
@AutoConfigureMockMvc
class ServeOneBowlTest {

	@Autowired
	private MockMvc mvc;

	@Test
	@DisplayName("手動の時計で営業を始め、ゆでて盛り付け、注文どおりに具材を入れて出すと100点になる")
	void serveOneBowl() throws Exception {
		String game = "/api/games/" + JsonPath.read(send(post("/api/games"), "{\"clock\":\"MANUAL\",\"seed\":42}"), "$.gameId");

		send(post(game + "/advance"), "{\"ms\":3000}");
		send(post(game + "/zarus/1/boil"), null);
		String state = send(post(game + "/advance"), "{\"ms\":20000}");
		List<String> customerIds = JsonPath.read(state, "$.seats[?(@.customer)].customer.id");
		String customerId = customerIds.getFirst();
		send(post(game + "/zarus/1/plate"), "{\"bowl\":1,\"customerId\":\"" + customerId + "\"}");
		List<Map<String, String>> orders = JsonPath.read(state, "$.seats[?(@.customer)].customer.order");
		Map<String, String> order = orders.getFirst();
		for (Map.Entry<String, String> item : order.entrySet()) {
			send(put(game + "/bowls/1/ingredients/" + item.getKey()), "{\"amount\":\"" + item.getValue() + "\"}");
		}

		mvc.perform(post(game + "/bowls/1/serve").contentType(MediaType.APPLICATION_JSON)
				.content("{\"customerId\":\"" + customerId + "\"}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.score").value(100))
				.andExpect(jsonPath("$.servedCount").value(1))
				.andExpect(jsonPath("$.bowls[0].state").value("EMPTY"));
		mvc.perform(get(game).param("since", "0"))
				.andExpect(jsonPath("$.events[?(@.type == 'SERVE_CORRECT')].customerId").value(customerId));
	}

	/** 操作を送り、200 か 201 であることを確かめて、返事の本文を返す。 */
	private String send(MockHttpServletRequestBuilder request, String body) throws Exception {
		if (body != null) {
			request.contentType(MediaType.APPLICATION_JSON).content(body);
		}
		return mvc.perform(request)
				.andExpect(result -> {
					int code = result.getResponse().getStatus();
					if (code != 200 && code != 201) {
						throw new AssertionError("ステータスが " + code + ": " + result.getResponse().getContentAsString());
					}
				})
				.andReturn().getResponse().getContentAsString();
	}
}
