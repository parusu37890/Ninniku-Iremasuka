package io.github.parusu37890.ninniku.integration;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

import io.github.parusu37890.ninniku.integration.HttpGame.Reply;

/**
 * 受け入れ条件 15 を HTTP から確かめる（詳細設計 10.2、NIN-54）。
 * 同じシードで営業を2つ作って同じ操作を送り、途中の返事も含めて、gameId のほかがすべて同じかを比べる。
 */
@SpringBootTest
@AutoConfigureMockMvc
class SameSeedTest {

	private static final int STEPS = 400;
	private static final String[] CALLS = { "YASAI", "NINNIKU", "ABURA" };
	private static final String[] AMOUNTS = { "SUKUNAME", "FUTSU", "MASHI", "MASHIMASHI", "NASHI" };
	private static final String[] ON_OFF = { "KARAME", "TAMANEGI", "CHEESE", "UZURA" };

	@Autowired
	private MockMvc mvc;

	@ParameterizedTest(name = "シード {0}")
	@ValueSource(longs = { 0L, 1L, 42L, 12_345L, 777_777L, 9_007_199_254_740_991L })
	@DisplayName("同じシード・同じ操作なら、すべての返事が同じになり、3アウトで終わる")
	void sameSeedSameReplies(long seed) throws Exception {
		List<String> first = play(seed, seed);
		List<String> second = play(seed, seed);

		assertThat(first).isEqualTo(second);
		assertThat(first.getLast()).contains("\"phase\":\"GAME_OVER\"").contains("SERVE_");
	}

	@Test
	@DisplayName("シードが違えば、同じ操作でも結果が変わる")
	void differentSeed() throws Exception {
		assertThat(play(1, 5)).isNotEqualTo(play(2, 5));
	}

	/** 操作の台本を scriptSeed から作って送り、ステータスと本文（gameId は消す）の一覧を返す。 */
	private List<String> play(long seed, long scriptSeed) throws Exception {
		Random random = new Random(scriptSeed);
		HttpGame game = HttpGame.running(mvc, seed);
		List<String> replies = new ArrayList<>();
		for (int step = 0; step < STEPS; step++) {
			int zaru = random.nextInt(1, 5);
			int bowl = random.nextInt(1, 5);
			String customerId = "c" + random.nextInt(1, 12);
			Reply reply = switch (random.nextInt(9)) {
				case 0, 1 -> game.boil(zaru);
				case 2 -> game.plate(zaru, bowl, customerId);
				case 3 -> game.plate(zaru, bowl, null);
				case 4 -> game.assign(bowl, customerId);
				case 5 -> game.put(bowl, CALLS[random.nextInt(CALLS.length)], AMOUNTS[random.nextInt(AMOUNTS.length)]);
				case 6 -> game.put(bowl, ON_OFF[random.nextInt(ON_OFF.length)], "ARI");
				case 7 -> game.serve(bowl, customerId);
				default -> game.call("DELETE", (random.nextBoolean() ? "/bowls/" : "/zarus/") + bowl, null);
			};
			replies.add(record(game, reply));
			replies.add(record(game, game.advance(random.nextInt(1, 1_500))));
		}
		replies.add(record(game, game.get(0)));
		return replies;
	}

	private static String record(HttpGame game, Reply reply) {
		return reply.status() + " " + reply.text().replace(game.id(), "ID");
	}
}
