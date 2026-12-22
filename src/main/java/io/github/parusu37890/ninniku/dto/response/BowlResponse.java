package io.github.parusu37890.ninniku.dto.response;

import java.util.Map;

import io.github.parusu37890.ninniku.domain.Amount;
import io.github.parusu37890.ninniku.domain.Bowl;
import io.github.parusu37890.ninniku.domain.BowlState;
import io.github.parusu37890.ninniku.domain.Ingredient;

/** 作業台の丼（詳細設計 3.5）。 */
public record BowlResponse(
		int no,
		BowlState state,
		String noodleId,
		String customerId,
		Map<Ingredient, Amount> ingredients) {

	static BowlResponse of(Bowl bowl) {
		return new BowlResponse(bowl.no(), bowl.state(), bowl.noodleId(), bowl.customerId(), bowl.ingredients());
	}
}
