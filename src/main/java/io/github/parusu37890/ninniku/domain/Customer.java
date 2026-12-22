package io.github.parusu37890.ninniku.domain;

/** 席にいる客（詳細設計 3.3）。期限の残りなどは Game が書き換える。 */
public final class Customer {

	private final String id;
	private final Order order;
	/** 座った時点で決めた提供期限の長さ。 */
	private final int deadlineMs;
	/** 期限の残り。期限を過ぎると負になる。 */
	private int deadlineRemainingMs;
	private CustomerState state = CustomerState.WAITING;

	Customer(String id, Order order, int deadlineMs) {
		this.id = id;
		this.order = order;
		this.deadlineMs = deadlineMs;
		this.deadlineRemainingMs = deadlineMs;
	}

	/** 期限の残りを減らす。負になったら期限を過ぎた状態にする（詳細設計 6.2）。 */
	void countDown(int ms) {
		deadlineRemainingMs -= ms;
		if (deadlineRemainingMs < 0) {
			state = CustomerState.OVERDUE;
		}
	}

	public String id() {
		return id;
	}

	public Order order() {
		return order;
	}

	public int deadlineMs() {
		return deadlineMs;
	}

	public int deadlineRemainingMs() {
		return deadlineRemainingMs;
	}

	public CustomerState state() {
		return state;
	}
}
