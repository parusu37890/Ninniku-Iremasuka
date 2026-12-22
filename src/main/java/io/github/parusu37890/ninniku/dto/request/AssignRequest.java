package io.github.parusu37890.ninniku.dto.request;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/** 客なしの丼を客にひも付ける（詳細設計 4.2、NIN-64）。 */
public record AssignRequest(@NotNull @Pattern(regexp = CustomerIds.PATTERN) String customerId) {
}
