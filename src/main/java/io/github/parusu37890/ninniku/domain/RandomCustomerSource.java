package io.github.parusu37890.ninniku.domain;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;

/**
 * シードから乱数で客を出す（詳細設計 7章）。
 * シードから決まった順に split() して、来店・客（注文）・席の3本の流れを作る。
 * 流れが分かれているので、満席で入店しなかったかどうかで来店の時刻がずれることはない。
 * 同じシードなら、どう遊んでも客の来る時刻と、n 番目に座った客の注文は同じになる。
 */
public final class RandomCustomerSource implements CustomerSource {

	private static final Amount[] CALL_AMOUNTS = {
			Amount.SUKUNAME, Amount.FUTSU, Amount.MASHI, Amount.MASHIMASHI };

	private final GameRules rules;
	private final SplittableRandom arrivalRandom;
	private final SplittableRandom orderRandom;
	private final SplittableRandom seatRandom;

	public RandomCustomerSource(GameRules rules, long seed) {
		this.rules = rules;
		SplittableRandom root = new SplittableRandom(seed);
		// この順番を変えると、同じシードでも別の流れになる
		this.arrivalRandom = root.split();
		this.orderRandom = root.split();
		this.seatRandom = root.split();
	}

	/** 基準の間隔（20秒から5分かけて6秒まで縮む）× 0.7〜1.3 の一様乱数。100ミリ秒単位に切り捨てる。 */
	@Override
	public int nextArrivalIntervalMs(long gameTimeMs) {
		double jitter = rules.arrivalJitterMin()
				+ (rules.arrivalJitterMax() - rules.arrivalJitterMin()) * arrivalRandom.nextDouble();
		return Difficulty.floorToTick(Difficulty.baseArrivalIntervalMs(rules, gameTimeMs) * jitter);
	}

	/** ヤサイ・ニンニク・アブラは4段階から等確率、カラメとトッピング3種はそれぞれ50%で付ける。 */
	@Override
	public Order nextOrder() {
		Map<Ingredient, Amount> items = new EnumMap<>(Ingredient.class);
		// 乱数を引く順番は Ingredient の宣言順で決まっている
		for (Ingredient ingredient : Ingredient.values()) {
			if (ingredient.isCall()) {
				items.put(ingredient, CALL_AMOUNTS[orderRandom.nextInt(CALL_AMOUNTS.length)]);
			} else if (orderRandom.nextBoolean()) {
				items.put(ingredient, Amount.ARI);
			}
		}
		return new Order(items);
	}

	/** 空いている席から等確率で1つ選ぶ。 */
	@Override
	public int chooseSeat(List<Integer> emptySeatNos) {
		return emptySeatNos.get(seatRandom.nextInt(emptySeatNos.size()));
	}
}
