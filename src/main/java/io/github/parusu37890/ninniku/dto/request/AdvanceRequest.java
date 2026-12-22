package io.github.parusu37890.ninniku.dto.request;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/** 時間を進める（手動の時計だけ。詳細設計 4.2）。100の倍数でなくてよい。 */
public record AdvanceRequest(@NotNull @Min(1) @Max(600_000) Long ms) {
}
