package io.github.parusu37890.ninniku.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Random;
import java.util.Set;
import java.util.TreeSet;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import io.github.parusu37890.ninniku.domain.Amount;
import io.github.parusu37890.ninniku.domain.BowlState;
import io.github.parusu37890.ninniku.domain.ClockType;
import io.github.parusu37890.ninniku.domain.Ingredient;
import io.github.parusu37890.ninniku.domain.MutableClock;
import io.github.parusu37890.ninniku.domain.PauseReason;
import io.github.parusu37890.ninniku.domain.Phase;
import io.github.parusu37890.ninniku.domain.RuleViolation;
import io.github.parusu37890.ninniku.domain.TestRules;
import io.github.parusu37890.ninniku.domain.ZaruState;
import io.github.parusu37890.ninniku.dto.response.BowlResponse;
import io.github.parusu37890.ninniku.dto.response.GameStateResponse;
import io.github.parusu37890.ninniku.dto.response.SeatResponse;
import io.github.parusu37890.ninniku.dto.response.ZaruResponse;
import io.github.parusu37890.ninniku.repository.InMemoryGameRepository;

/**
 * 受け入れ条件 15: 同じシードで同じ操作をすれば、同じ判定になる（詳細設計 10.2）。
 * 同じシードで営業を2つ作り、同じ台本を流して、出来事の一覧と gameId を除いた状態を比べる。
 */
class DeterminismTest {

	/** 台本を何回まで繰り返すか。1回で1秒進めるので、どのシードでも3アウトで終わるまで足りる長さにする。 */
	private static final int MAX_STEPS = 1_000;

	private final GameService service = new GameService(new InMemoryGameRepository(), TestRules.defaults(),
			new MutableClock());

	@ParameterizedTest(name = "シード {0}")
	@ValueSource(longs = { 0L, 1L, 42L, 12_345L, 9_007_199_254_740_991L })
	@DisplayName("同じシードと同じ台本なら、出来事の一覧と gameId を除いた状態が同じ")
	void sameSeedSameResult(long seed) {
		String first = play(seed);
		String second = play(seed);

		GameStateResponse a = service.get(first, 0);
		GameStateResponse b = service.get(second, 0);
		assertThat(a.phase()).isEqualTo(Phase.GAME_OVER);
		assertThat(a).usingRecursiveComparison().ignoringFields("gameId").isEqualTo(b);
	}

	/**
	 * 台本: 空いたざるでゆで、取れる麺を丼を持たない客の丼に入れ、具材を入れて出す。
	 * 3杯に1杯はヤサイの量をわざと間違え、断られる操作（空の丼の提供）も混ぜる。1回ごとに1秒進める。
	 */
	private String play(long seed) {
		String id = service.start(ClockType.MANUAL, seed).gameId();
		service.advance(id, 3_000);
		int served = 0;
		for (int step = 0; step < MAX_STEPS; step++) {
			GameStateResponse state = service.get(id, 0);
			if (state.phase() == Phase.GAME_OVER) {
				break;
			}
			for (ZaruResponse zaru : state.zarus()) {
				if (zaru.state() == ZaruState.EMPTY) {
					service.boil(id, zaru.no());
				}
			}
			plateForWaitingCustomer(id, service.get(id, 0));
			for (BowlResponse bowl : service.get(id, 0).bowls()) {
				if (bowl.state() == BowlState.ASSIGNED) {
					Map<Ingredient, Amount> order = customerOrder(service.get(id, 0), bowl.customerId());
					order.forEach((ingredient, amount) -> service.putIngredient(id, bowl.no(), ingredient, amount));
					if (served % 3 == 2) {
						service.putIngredient(id, bowl.no(), Ingredient.YASAI, Amount.MASHIMASHI);
					}
					service.serve(id, bowl.no(), bowl.customerId());
					served++;
				}
			}
			tryRejected(() -> service.serve(id, 1, "c1"));
			service.advance(id, 1_000);
		}
		return id;
	}

	/**
	 * 取れる麺があれば、丼を持たない先頭の客の丼に入れる。
	 * 番号が4の倍数の客は放っておき、期限切れのアウトを出して営業を終わらせる。
	 */
	private void plateForWaitingCustomer(String id, GameStateResponse state) {
		List<String> withBowl = state.bowls().stream().map(BowlResponse::customerId).toList();
		String customerId = state.seats().stream()
				.map(SeatResponse::customer)
				.filter(customer -> customer != null && !withBowl.contains(customer.id()))
				.filter(customer -> Integer.parseInt(customer.id().substring(1)) % 4 != 0)
				.map(customer -> customer.id())
				.findFirst().orElse(null);
		ZaruResponse zaru = state.zarus().stream()
				.filter(z -> z.state() == ZaruState.READY || z.state() == ZaruState.SOGGY)
				.findFirst().orElse(null);
		BowlResponse bowl = state.bowls().stream()
				.filter(b -> b.state() == BowlState.EMPTY)
				.findFirst().orElse(null);
		if (customerId != null && zaru != null && bowl != null) {
			service.plate(id, zaru.no(), bowl.no(), customerId);
		}
	}

	private static Map<Ingredient, Amount> customerOrder(GameStateResponse state, String customerId) {
		return state.seats().stream()
				.map(SeatResponse::customer)
				.filter(customer -> customer != null && customer.id().equals(customerId))
				.findFirst().orElseThrow().order();
	}

	private static void tryRejected(Runnable action) {
		try {
			action.run();
		} catch (RuleViolation ignored) {
			// 断られても時間は進む（詳細設計 5.2）。台本の一部として流す
		}
	}

	@ParameterizedTest(name = "シード {0}")
	@ValueSource(longs = { 0L, 1L, 42L, 12_345L, 9_007_199_254_740_991L })
	@DisplayName("すべての操作をでたらめな順に混ぜても、同じ操作の列なら結果が同じ")
	void sameSeedSameResultWithEveryOperation(long seed) {
		Set<String> succeeded = new TreeSet<>();
		String first = playRandomly(seed, succeeded);
		String second = playRandomly(seed, new TreeSet<>());

		// 断られてばかりの台本では確かめたことにならないので、どの操作も1回は成功していることを見る
		assertThat(succeeded).containsExactlyInAnyOrder("boil", "discardNoodle", "plate", "plateWithoutCustomer",
				"assign", "put", "serve", "discardBowl", "pause", "resume");
		assertThat(service.get(first, 0)).usingRecursiveComparison().ignoringFields("gameId")
				.isEqualTo(service.get(second, 0));
	}

	/** 操作の種類・番号・進める時間を、シードから決まる乱数で選ぶ台本。成功した操作の名前を succeeded に入れる。 */
	private String playRandomly(long seed, Set<String> succeeded) {
		Random random = new Random(seed);
		String id = service.start(ClockType.MANUAL, seed).gameId();
		service.advance(id, 3_000);
		for (int step = 0; step < MAX_STEPS; step++) {
			int zaru = random.nextInt(1, 5);
			int bowl = random.nextInt(1, 5);
			Ingredient ingredient = Ingredient.values()[random.nextInt(Ingredient.values().length)];
			Amount amount = ingredient.isCall() ? Amount.MASHI : Amount.ARI;
			List<String> seated = service.get(id, 0).seats().stream()
					.map(SeatResponse::customer).filter(Objects::nonNull).map(customer -> customer.id()).toList();
			String customerId = seated.isEmpty() ? "c1" : seated.get(random.nextInt(seated.size()));
			int dice = random.nextInt(100);
			if (dice < 25) {
				attempt("boil", succeeded, () -> service.boil(id, zaru));
			} else if (dice < 27) {
				attempt("discardNoodle", succeeded, () -> service.discardNoodle(id, zaru));
			} else if (dice < 42) {
				attempt("plate", succeeded, () -> service.plate(id, zaru, bowl, customerId));
			} else if (dice < 57) {
				attempt("plateWithoutCustomer", succeeded, () -> service.plate(id, zaru, bowl, null));
			} else if (dice < 72) {
				attempt("assign", succeeded, () -> service.assignBowl(id, bowl, customerId));
			} else if (dice < 87) {
				attempt("put", succeeded, () -> service.putIngredient(id, bowl, ingredient, amount));
			} else if (dice < 95) {
				attempt("serve", succeeded, () -> service.serve(id, bowl, customerId));
			} else if (dice < 98) {
				attempt("discardBowl", succeeded, () -> service.discardBowl(id, bowl));
			} else {
				attempt("pause", succeeded, () -> service.pause(id, PauseReason.MANUAL));
				attempt("resume", succeeded, () -> service.resume(id));
			}
			// 100ミリ秒の倍数でない時間も混ぜる（端数の繰り越しも同じになる）
			service.advance(id, random.nextInt(1, 600));
		}
		return id;
	}

	private static void attempt(String name, Set<String> succeeded, Runnable action) {
		try {
			action.run();
			succeeded.add(name);
		} catch (RuleViolation ignored) {
			// 断られることも台本の一部
		}
	}
}
