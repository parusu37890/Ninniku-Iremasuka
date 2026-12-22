package io.github.parusu37890.ninniku.dto.response;

import java.util.Map;

import io.github.parusu37890.ninniku.domain.Amount;
import io.github.parusu37890.ninniku.domain.Customer;
import io.github.parusu37890.ninniku.domain.CustomerState;
import io.github.parusu37890.ninniku.domain.Ingredient;

/** 席にいる客（詳細設計 3.3）。order には注文をすべて入れる。 */
public record CustomerResponse(
		String id,
		CustomerState state,
		Map<Ingredient, Amount> order,
		int deadlineMs,
		int deadlineRemainingMs) {

	static CustomerResponse of(Customer customer) {
		return new CustomerResponse(customer.id(), customer.state(), customer.order().items(),
				customer.deadlineMs(), customer.deadlineRemainingMs());
	}
}
