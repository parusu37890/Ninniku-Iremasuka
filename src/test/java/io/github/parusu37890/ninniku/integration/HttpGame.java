package io.github.parusu37890.ninniku.integration;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import com.jayway.jsonpath.DocumentContext;
import com.jayway.jsonpath.JsonPath;

/** 結合テストで、1つの営業を HTTP から操作する道具。返事はステータスと本文をそのまま返す。 */
final class HttpGame {

	/** HTTP の返事。 */
	record Reply(int status, String text) {

		DocumentContext json() {
			return JsonPath.parse(text);
		}

		<T> T read(String path) {
			return json().read(path);
		}
	}

	private final MockMvc mvc;
	private final String id;

	private HttpGame(MockMvc mvc, String id) {
		this.mvc = mvc;
		this.id = id;
	}

	/** 本文（JSON）を渡して営業を始める。 */
	static HttpGame start(MockMvc mvc, String body) throws Exception {
		Reply reply = send(mvc, "POST", "/api/games", body);
		if (reply.status() != 201) {
			throw new AssertionError("営業を始められない: " + reply);
		}
		return new HttpGame(mvc, reply.read("$.gameId"));
	}

	/** 手動の時計で営業を始め、カウントダウンを終える。最初の客が座っている。 */
	static HttpGame running(MockMvc mvc, long seed) throws Exception {
		HttpGame game = start(mvc, "{\"clock\":\"MANUAL\",\"seed\":" + seed + "}");
		game.advance(3_000);
		return game;
	}

	static Reply send(MockMvc mvc, String method, String url, String body) throws Exception {
		MockHttpServletRequestBuilder request = MockMvcRequestBuilders.request(HttpMethod.valueOf(method), url);
		if (body != null) {
			request.contentType(MediaType.APPLICATION_JSON).content(body);
		}
		MockHttpServletResponse response = mvc.perform(request).andReturn().getResponse();
		return new Reply(response.getStatus(), response.getContentAsString(StandardCharsets.UTF_8));
	}

	String id() {
		return id;
	}

	/** この営業の操作を送る。suffix は /pause など。 */
	Reply call(String method, String suffix, String body) throws Exception {
		return send(mvc, method, "/api/games/" + id + suffix, body);
	}

	Reply get(long since) throws Exception {
		return call("GET", "?since=" + since, null);
	}

	Reply advance(long ms) throws Exception {
		return call("POST", "/advance", "{\"ms\":" + ms + "}");
	}

	Reply boil(int zaru) throws Exception {
		return call("POST", "/zarus/" + zaru + "/boil", null);
	}

	Reply plate(int zaru, int bowl, String customerId) throws Exception {
		return call("POST", "/zarus/" + zaru + "/plate", customerId == null
				? "{\"bowl\":" + bowl + "}"
				: "{\"bowl\":" + bowl + ",\"customerId\":\"" + customerId + "\"}");
	}

	Reply assign(int bowl, String customerId) throws Exception {
		return call("POST", "/bowls/" + bowl + "/assign", "{\"customerId\":\"" + customerId + "\"}");
	}

	Reply put(int bowl, String ingredient, String amount) throws Exception {
		return call("PUT", "/bowls/" + bowl + "/ingredients/" + ingredient, "{\"amount\":\"" + amount + "\"}");
	}

	Reply serve(int bowl, String customerId) throws Exception {
		return call("POST", "/bowls/" + bowl + "/serve", "{\"customerId\":\"" + customerId + "\"}");
	}

	/** 席にいる客の ID（席の番号順）。 */
	List<String> seated() throws Exception {
		return get(0).read("$.seats[?(@.customer)].customer.id");
	}

	/** 席にいる客の注文どおりに、丼へ具材を入れる。 */
	void fillAsOrdered(int bowl, String customerId) throws Exception {
		List<Map<String, String>> orders = get(0).read("$.seats[?(@.customer.id == '" + customerId + "')].customer.order");
		for (Map.Entry<String, String> item : orders.getFirst().entrySet()) {
			put(bowl, item.getKey(), item.getValue());
		}
	}
}
