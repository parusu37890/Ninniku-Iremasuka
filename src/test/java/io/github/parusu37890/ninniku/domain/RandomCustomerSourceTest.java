package io.github.parusu37890.ninniku.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.provider.EnumSource;

/** 乱数で客を出す（詳細設計 7章・10.2、受け入れ条件 15）。 */
class RandomCustomerSourceTest {

	private final GameRules rules = TestRules.defaults();

	@Test
	@DisplayName("来店の間隔は、基準の間隔の0.7〜1.3倍で、100ミリ秒単位")
	void intervalWithinJitter() {
		RandomCustomerSource source = new RandomCustomerSource(rules, 42);

		for (int i = 0; i < 1_000; i++) {
			int interval = source.nextArrivalIntervalMs(0);
			assertThat(interval).isBetween(14_000, 26_000);
			assertThat(interval % 100).isZero();
		}
	}

	@Test
	@DisplayName("5分を過ぎると、来店の間隔は6秒の0.7〜1.3倍になる")
	void intervalAfterRampUp() {
		RandomCustomerSource source = new RandomCustomerSource(rules, 42);

		for (int i = 0; i < 1_000; i++) {
			assertThat(source.nextArrivalIntervalMs(400_000)).isBetween(4_200, 7_800);
		}
	}

	@Test
	@DisplayName("ヤサイ・ニンニク・アブラは4段階のどれもおよそ同じ割合で出て、カラメとトッピングはおよそ半分で付く")
	void orderDistribution() {
		RandomCustomerSource source = new RandomCustomerSource(rules, 7);
		Map<Amount, Integer> yasai = new EnumMap<>(Amount.class);
		int cheese = 0;
		int n = 8_000;

		for (int i = 0; i < n; i++) {
			Order order = source.nextOrder();
			yasai.merge(order.items().get(Ingredient.YASAI), 1, Integer::sum);
			if (order.items().containsKey(Ingredient.CHEESE)) {
				cheese++;
			}
		}

		assertThat(yasai.keySet()).containsExactlyInAnyOrder(
				Amount.SUKUNAME, Amount.FUTSU, Amount.MASHI, Amount.MASHIMASHI);
		assertThat(yasai.values()).allSatisfy(count -> assertThat(count).isBetween(n / 4 - 300, n / 4 + 300));
		assertThat(cheese).isBetween(n / 2 - 300, n / 2 + 300);
	}

	@Test
	@DisplayName("席は、空いている席の中から選ぶ")
	void choosesFromEmptySeats() {
		RandomCustomerSource source = new RandomCustomerSource(rules, 3);
		List<Integer> empty = List.of(2, 5, 6);

		for (int i = 0; i < 100; i++) {
			assertThat(source.chooseSeat(empty)).isIn(empty);
		}
	}

	@Test
	@DisplayName("注文や席の乱数を引いても、来店の間隔の流れは変わらない")
	void streamsAreIndependent() {
		RandomCustomerSource onlyArrivals = new RandomCustomerSource(rules, 99);
		RandomCustomerSource mixed = new RandomCustomerSource(rules, 99);

		for (int i = 0; i < 50; i++) {
			mixed.nextOrder();
			mixed.chooseSeat(List.of(1, 2, 3));
			assertThat(mixed.nextArrivalIntervalMs(0)).isEqualTo(onlyArrivals.nextArrivalIntervalMs(0));
		}
	}

	/** 営業を1つ作り、決めた操作の台本を流して、出来事の一覧を返す。 */
	private List<GameEvent> play(long seed, Consumer<Game> script) {
		Game game = new Game(rules, new RandomCustomerSource(rules, seed));
		script.accept(game);
		return new ArrayList<>(game.eventsSince(0));
	}

	/** 6分遊ぶ台本。ざる1〜4で、空いたらゆで直し続ける。 */
	private void busyScript(Game game) {
		game.advance(3_000);
		for (int second = 0; second < 360 && game.phase() == Phase.RUNNING; second++) {
			for (Zaru zaru : game.zarus()) {
				if (zaru.state() == ZaruState.EMPTY) {
					game.boil(zaru.no());
				}
			}
			game.advance(1_000);
		}
	}

	@ParameterizedTest(name = "シード {0}")
	@ValueSource(longs = { 0, 1, 42, 9_007_199_254_740_991L })
	@DisplayName("同じシードで同じ操作をすると、出来事がまったく同じになる")
	void sameSeedSameEvents(long seed) {
		assertThat(play(seed, this::busyScript)).isEqualTo(play(seed, this::busyScript));
	}

	@Test
	@DisplayName("シードが違うと、客の流れが変わる")
	void differentSeedDifferentFlow() {
		assertThat(play(1, this::busyScript)).isNotEqualTo(play(2, this::busyScript));
	}

	@Test
	@DisplayName("来店の間隔は、0.7〜1.3倍の中でかたよらずに散らばる")
	void intervalIsUniform() {
		RandomCustomerSource source = new RandomCustomerSource(rules, 42);
		int n = 12_000;
		int[] buckets = new int[4];

		for (int i = 0; i < n; i++) {
			// 14000〜26000 を3秒ずつの4つに分ける
			buckets[Math.min((source.nextArrivalIntervalMs(0) - 14_000) / 3_000, 3)]++;
		}

		assertThat(buckets).satisfies(counts -> {
			for (int count : counts) {
				assertThat(count).isBetween(n / 4 - 300, n / 4 + 300);
			}
		});
	}

	@ParameterizedTest(name = "{0}")
	@EnumSource(Ingredient.class)
	@DisplayName("7つの具材のどれも、決めた割合で注文に入る")
	void everyIngredientFollowsDistribution(Ingredient ingredient) {
		RandomCustomerSource source = new RandomCustomerSource(rules, 11);
		Map<Amount, Integer> counts = new EnumMap<>(Amount.class);
		int n = 8_000;

		for (int i = 0; i < n; i++) {
			counts.merge(source.nextOrder().items().getOrDefault(ingredient, Amount.NASHI), 1, Integer::sum);
		}

		Set<Amount> choices = switch (ingredient) {
			case YASAI, NINNIKU, ABURA -> Set.of(Amount.SUKUNAME, Amount.FUTSU, Amount.MASHI, Amount.MASHIMASHI);
			case KARAME, TAMANEGI, CHEESE, UZURA -> Set.of(Amount.ARI, Amount.NASHI);
		};
		int expected = n / choices.size();
		assertThat(counts.keySet()).isEqualTo(choices);
		assertThat(counts.values()).allSatisfy(count -> assertThat(count).isBetween(expected - 300, expected + 300));
	}

	@Test
	@DisplayName("席は、空いている席からかたよらずに選ぶ")
	void seatsAreUniform() {
		RandomCustomerSource source = new RandomCustomerSource(rules, 3);
		Map<Integer, Integer> counts = new HashMap<>();
		int n = 6_000;

		for (int i = 0; i < n; i++) {
			counts.merge(source.chooseSeat(List.of(1, 2, 3, 4, 5, 6)), 1, Integer::sum);
		}

		assertThat(counts).hasSize(6);
		assertThat(counts.values()).allSatisfy(count -> assertThat(count).isBetween(n / 6 - 200, n / 6 + 200));
	}

	@Test
	@DisplayName("来店や席の乱数を引いても、注文の流れは変わらない")
	void ordersAreIndependent() {
		RandomCustomerSource onlyOrders = new RandomCustomerSource(rules, 99);
		RandomCustomerSource mixed = new RandomCustomerSource(rules, 99);

		for (int i = 0; i < 50; i++) {
			mixed.nextArrivalIntervalMs(0);
			mixed.chooseSeat(List.of(1, 2, 3));
			assertThat(mixed.nextOrder()).isEqualTo(onlyOrders.nextOrder());
		}
	}
}
