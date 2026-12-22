package io.github.parusu37890.ninniku.domain;

/** 席（詳細設計 3.3）。空席なら customer は null。 */
public record Seat(int no, Customer customer) {

	public boolean isEmpty() {
		return customer == null;
	}
}
