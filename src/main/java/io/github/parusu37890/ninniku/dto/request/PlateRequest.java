package io.github.parusu37890.ninniku.dto.request;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/**
 * 麺を丼に入れる（詳細設計 4.2）。
 * 丼の番号の上限は作業台の枠の数（調整値）なので、ここではなく GameService で確かめる。
 * customerId は省ける。省くと客なしの丼になり、あとで「丼を客にひも付ける」で客を選ぶ（NIN-64）。
 */
public record PlateRequest(
		@NotNull @Min(1) Integer bowl,
		@Pattern(regexp = CustomerIds.PATTERN) String customerId) {
}
