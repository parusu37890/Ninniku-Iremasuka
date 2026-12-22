package io.github.parusu37890.ninniku.integration;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.function.ToLongFunction;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 決まった手順で動くボットを API から多数回遊ばせ、難しさの数字を出す（詳細設計 10.3、NIN-59）。
 *
 * <p>合否を決めるテストではないので、名前を Test で終わらせず、ふだんの {@code ./mvnw verify} では動かさない。
 * 動かすときは {@code ./mvnw test -Dtest=BotReport}。結果は target/bot-report.md に書く。
 * 調整値は {@code -Dgame.rules.arrival-interval-min=5s} のように渡すと、変えて試せる。
 * 遊ぶ回数は {@code -Dbot.games=50} で変えられる。営業はメモリに残るので、大きく増やすとメモリが足りなくなる。
 */
@SpringBootTest
@AutoConfigureMockMvc
class BotReport {

	/** これより長く続いたら打ち切る（ゲーム内の時間）。 */
	private static final long LIMIT_MS = 30 * 60_000L;
	private static final long WAIT_MS = 200;

	/**
	 * ボットの腕前。
	 *
	 * @param actionMs 操作1回にかかる時間（見る・考える時間を含む）
	 * @param mistake 具材を1つ入れるときに量を間違え、気づかずに出す確率
	 * @param escapes 間に合わない客に、できていない丼を出してアウトを避けるか
	 */
	private record Skill(String name, long actionMs, double mistake, boolean escapes) {
	}

	private static final List<Skill> SKILLS = List.of(
			new Skill("速い", 600, 0, false),
			new Skill("ふつう", 1_000, 0.01, false),
			new Skill("ゆっくり", 1_300, 0.02, false),
			new Skill("はじめて", 1_600, 0.03, false),
			new Skill("はじめて＋誤提供で逃げる", 1_600, 0.03, true));

	private record Outcome(long timeMs, boolean finished, long score, long served, long wrong) {

		/** 1杯（誤提供も含む）を出すのにかかった時間の平均。 */
		long msPerBowl() {
			return timeMs / Math.max(1, served + wrong);
		}

		/** 伸びの減点の合計。スコアから基本点と誤提供を除いた残り。 */
		long soggyPoints() {
			return score - 100 * served + 50 * wrong;
		}
	}

	@Autowired
	private MockMvc mvc;

	private final JsonMapper mapper = new JsonMapper();

	@Test
	@DisplayName("ボットに遊ばせて、もつ時間・スコア・失点を表にする")
	void report() throws Exception {
		int games = Integer.getInteger("bot.games", 100);
		StringBuilder table = new StringBuilder("各 " + games + " 回（シード 1〜" + games + "）、最長 "
				+ LIMIT_MS / 60_000 + " 分で打ち切り。数字は 下位10% / 中央 / 上位10%。\n\n"
				+ "| ボット | もつ時間 | スコア | 提供杯数 | 誤提供（平均） | 伸びの減点（平均） | 1杯にかかった秒（平均） | 30分もった割合 |\n"
				+ "|---|---|---|---|---|---|---|---|\n");
		for (Skill skill : SKILLS) {
			List<Outcome> outcomes = new ArrayList<>();
			for (long seed = 1; seed <= games; seed++) {
				outcomes.add(play(skill, seed));
			}
			table.append("| ").append(skill.name()).append("（").append(skill.actionMs() / 1000.0).append("秒） | ")
					.append(spread(outcomes, Outcome::timeMs, true)).append(" | ")
					.append(spread(outcomes, Outcome::score, false)).append(" | ")
					.append(spread(outcomes, Outcome::served, false)).append(" | ")
					.append(average(outcomes, Outcome::wrong)).append(" | ")
					.append(average(outcomes, Outcome::soggyPoints)).append(" | ")
					.append("%.1f".formatted(outcomes.stream().mapToLong(Outcome::msPerBowl).average().orElse(0) / 1_000))
					.append(" | ")
					.append(Math.round(100.0 * outcomes.stream().filter(o -> !o.finished()).count() / games)).append("% |\n");
		}
		Files.writeString(Path.of("target", "bot-report.md"), table);
		System.out.println(table);
	}

	/** 1回遊ぶ。「見て決める → 操作の時間だけ進める → 操作する」を繰り返す。 */
	private Outcome play(Skill skill, long seed) throws Exception {
		Random random = new Random(seed);
		HttpGame game = HttpGame.running(mvc, seed);
		JsonNode state = parse(game.get(0));
		long wrong = 0;
		while (state.get("phase").asString().equals("RUNNING") && state.get("gameTimeMs").asLong() < LIMIT_MS) {
			Move move = decide(skill, state, random);
			state = parse(game.advance(move == null ? WAIT_MS : move.actions() * skill.actionMs()));
			if (move == null || !state.get("phase").asString().equals("RUNNING")) {
				continue;
			}
			HttpGame.Reply reply = move.send(game);
			// 進めている間に客が帰るなどして断られたら、見直して決め直す
			if (reply.status() == 200) {
				JsonNode after = parse(reply);
				if (move.serve() && after.get("servedCount").asLong() == state.get("servedCount").asLong()) {
					wrong++;
				}
				state = after;
			}
		}
		boolean finished = state.get("phase").asString().equals("GAME_OVER");
		return new Outcome(state.get("gameTimeMs").asLong(), finished, state.get("score").asLong(),
				state.get("servedCount").asLong(), wrong);
	}

	private interface Call {
		HttpGame.Reply send(HttpGame game) throws Exception;
	}

	/** 次の操作。actions は押す・スワイプするの回数。 */
	private record Move(int actions, boolean serve, Call call) {
		HttpGame.Reply send(HttpGame game) throws Exception {
			return call.send(game);
		}
	}

	private record Guest(String id, JsonNode order, long remainingMs, int bowl) {
	}

	/** 操作の優先順位: 出す → 逃げる → ゆでる → 退店の丼を捨てる → 具材を入れる → 麺を入れる。急ぐ客から。 */
	private static Move decide(Skill skill, JsonNode state, Random random) {
		List<Guest> guests = guests(state);
		for (Guest guest : guests) {
			if (guest.bowl() > 0 && nextIngredient(guest.order(), bowl(state, guest.bowl())) == null) {
				return new Move(1, true, game -> game.serve(guest.bowl(), guest.id()));
			}
		}
		long leaveMs = state.get("rules").get("leaveAfterOverdueMs").asLong();
		if (skill.escapes()) {
			for (Guest guest : guests) {
				if (guest.bowl() > 0 && guest.remainingMs() + leaveMs < 3 * skill.actionMs()) {
					return new Move(1, true, game -> game.serve(guest.bowl(), guest.id()));
				}
			}
		}
		long waiting = guests.stream().filter(guest -> guest.bowl() == 0).count();
		int inPot = 0;
		int emptyZaru = 0;
		int ripeZaru = 0;
		long ripest = -1;
		for (JsonNode zaru : state.get("zarus")) {
			String zaruState = zaru.get("state").asString();
			if (zaruState.equals("EMPTY")) {
				emptyZaru = zaru.get("no").asInt();
				continue;
			}
			inPot++;
			if (!zaruState.equals("BOILING") && zaru.get("boiledElapsedMs").asLong() > ripest) {
				ripest = zaru.get("boiledElapsedMs").asLong();
				ripeZaru = zaru.get("no").asInt();
			}
		}
		// 待っている客の数より1つ多くゆでておく
		if (emptyZaru > 0 && inPot < waiting + 1) {
			int zaru = emptyZaru;
			return new Move(1, false, game -> game.boil(zaru));
		}
		int emptyBowl = 0;
		for (JsonNode bowl : state.get("bowls")) {
			int no = bowl.get("no").asInt();
			if (bowl.get("state").asString().equals("ABANDONED")) {
				return new Move(1, false, game -> game.call("DELETE", "/bowls/" + no, null));
			}
			if (bowl.get("state").asString().equals("EMPTY")) {
				emptyBowl = no;
			}
		}
		for (Guest guest : guests) {
			if (guest.bowl() > 0) {
				Map.Entry<String, JsonNode> next = nextIngredient(guest.order(), bowl(state, guest.bowl()));
				String right = next.getValue().asString();
				boolean slip = !right.equals("ARI") && random.nextDouble() < skill.mistake();
				String amount = !slip ? right : right.equals("MASHI") ? "MASHIMASHI" : "MASHI";
				return new Move(1, false, game -> game.put(guest.bowl(), next.getKey(), amount));
			}
			if (ripeZaru > 0 && emptyBowl > 0) {
				int zaru = ripeZaru;
				int bowl = emptyBowl;
				return new Move(2, false, game -> game.plate(zaru, bowl, guest.id()));
			}
		}
		return null;
	}

	/** 座っている客を、期限の近い順に並べる。bowl は持っている丼の番号で、なければ 0。 */
	private static List<Guest> guests(JsonNode state) {
		List<Guest> guests = new ArrayList<>();
		for (JsonNode seat : state.get("seats")) {
			JsonNode customer = seat.get("customer");
			if (customer.isNull()) {
				continue;
			}
			String id = customer.get("id").asString();
			int bowlNo = 0;
			for (JsonNode bowl : state.get("bowls")) {
				if (bowl.get("state").asString().equals("ASSIGNED") && bowl.get("customerId").asString().equals(id)) {
					bowlNo = bowl.get("no").asInt();
				}
			}
			guests.add(new Guest(id, customer.get("order"), customer.get("deadlineRemainingMs").asLong(), bowlNo));
		}
		guests.sort(Comparator.comparingLong(Guest::remainingMs));
		return guests;
	}

	private static JsonNode bowl(JsonNode state, int no) {
		return state.get("bowls").get(no - 1);
	}

	/** まだ入れていない具材。量を間違えたものは気づかないので、入れ直さない。 */
	private static Map.Entry<String, JsonNode> nextIngredient(JsonNode order, JsonNode bowl) {
		return order.properties().stream().filter(item -> !bowl.get("ingredients").has(item.getKey())).findFirst()
				.orElse(null);
	}

	private JsonNode parse(HttpGame.Reply reply) {
		return mapper.readTree(reply.text());
	}

	private static String spread(List<Outcome> outcomes, ToLongFunction<Outcome> value, boolean time) {
		long[] sorted = outcomes.stream().mapToLong(value).sorted().toArray();
		return String.join(" / ", Arrays.stream(new double[] { 0.1, 0.5, 0.9 })
				.mapToObj(p -> sorted[(int) Math.round(p * (sorted.length - 1))])
				.map(v -> time ? "%d:%02d".formatted(v / 60_000, v / 1_000 % 60) : String.valueOf(v)).toList());
	}

	private static String average(List<Outcome> outcomes, ToLongFunction<Outcome> value) {
		return "%.1f".formatted(outcomes.stream().mapToLong(value).average().orElse(0));
	}
}
