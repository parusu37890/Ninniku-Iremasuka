package io.github.parusu37890.ninniku.dto.request;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/** 提供する（詳細設計 4.2）。 */
public record ServeRequest(@NotNull @Pattern(regexp = CustomerIds.PATTERN) String customerId) {
}
