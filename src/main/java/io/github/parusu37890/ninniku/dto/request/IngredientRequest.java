package io.github.parusu37890.ninniku.dto.request;

import io.github.parusu37890.ninniku.domain.Amount;
import jakarta.validation.constraints.NotNull;

/** 具材を入れる・直す・外す（詳細設計 4.2）。NASHI で取り除く。具材に合わない量は GameService で 400 にする。 */
public record IngredientRequest(@NotNull Amount amount) {
}
