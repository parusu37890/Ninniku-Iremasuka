package io.github.parusu37890.ninniku.domain;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.List;
import java.util.Map;

/**
 * テスト用の CustomerSource。決めた間隔・注文・席で客を出す（詳細設計 10.2）。
 * 決めたぶんを使い切ったら、間隔は最初に決めた一定の値、注文は普通の注文、席は空いている中でいちばん小さい番号にする。
 */
final class ScriptedCustomerSource implements CustomerSource {

	/** ヤサイ・ニンニク・アブラがすべて普通の注文。 */
	static final Order PLAIN_ORDER = new Order(Map.of(
			Ingredient.YASAI, Amount.FUTSU,
			Ingredient.NINNIKU, Amount.FUTSU,
			Ingredient.ABURA, Amount.FUTSU));

	private final int defaultIntervalMs;
	private final Deque<Integer> intervals = new ArrayDeque<>();
	private final Deque<Order> orders = new ArrayDeque<>();
	private final Deque<Integer> seats = new ArrayDeque<>();

	/** chooseSeat に渡された「空いている席の番号」の記録。 */
	final List<List<Integer>> offeredSeats = new ArrayList<>();
	/** nextArrivalIntervalMs に渡された「今のゲーム内の時刻」の記録。 */
	final List<Long> askedAtMs = new ArrayList<>();

	private ScriptedCustomerSource(int defaultIntervalMs) {
		this.defaultIntervalMs = defaultIntervalMs;
	}

	/** 客が一定の間隔で来る。 */
	static ScriptedCustomerSource every(int intervalMs) {
		return new ScriptedCustomerSource(intervalMs);
	}

	/** 最初のいくつかの間隔を決める。 */
	ScriptedCustomerSource intervals(Integer... intervalMs) {
		intervals.addAll(Arrays.asList(intervalMs));
		return this;
	}

	/** 座る客の注文を、座る順に決める。 */
	ScriptedCustomerSource orders(Order... nextOrders) {
		orders.addAll(Arrays.asList(nextOrders));
		return this;
	}

	/** 客が座る席を、座る順に決める。 */
	ScriptedCustomerSource seats(Integer... seatNos) {
		seats.addAll(Arrays.asList(seatNos));
		return this;
	}

	@Override
	public int nextArrivalIntervalMs(long gameTimeMs) {
		askedAtMs.add(gameTimeMs);
		return intervals.isEmpty() ? defaultIntervalMs : intervals.poll();
	}

	@Override
	public Order nextOrder() {
		return orders.isEmpty() ? PLAIN_ORDER : orders.poll();
	}

	@Override
	public int chooseSeat(List<Integer> emptySeatNos) {
		offeredSeats.add(List.copyOf(emptySeatNos));
		return seats.isEmpty() ? emptySeatNos.get(0) : seats.poll();
	}
}
