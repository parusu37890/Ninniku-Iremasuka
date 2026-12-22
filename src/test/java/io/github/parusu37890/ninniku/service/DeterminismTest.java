package io.github.parusu37890.ninniku.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import io.github.parusu37890.ninniku.domain.Amount;
import io.github.parusu37890.ninniku.domain.BowlState;
import io.github.parusu37890.ninniku.domain.ClockType;
import io.github.parusu37890.ninniku.domain.Ingredient;
import io.github.parusu37890.ninniku.domain.MutableClock;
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
}
