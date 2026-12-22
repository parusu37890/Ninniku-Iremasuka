package io.github.parusu37890.ninniku.dto.response;

import io.github.parusu37890.ninniku.domain.Seat;

/** 席（詳細設計 3.3）。空席なら customer は null。 */
public record SeatResponse(int no, CustomerResponse customer) {

	static SeatResponse of(Seat seat) {
		return new SeatResponse(seat.no(), seat.isEmpty() ? null : CustomerResponse.of(seat.customer()));
	}
}
