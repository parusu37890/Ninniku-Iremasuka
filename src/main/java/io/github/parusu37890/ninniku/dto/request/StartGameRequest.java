package io.github.parusu37890.ninniku.dto.request;

import io.github.parusu37890.ninniku.domain.ClockType;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

/**
 * 営業を始める（詳細設計 4.2）。どちらも省略でき、本文ごと省略してもよい。
 *
 * @param clock 時計の種類。省略したら REAL
 * @param seed  乱数のシード。0〜2^53−1（JavaScript で正確に扱える範囲）。省略したらサーバーが選ぶ
 */
public record StartGameRequest(
		ClockType clock,
		@Min(0) @Max(StartGameRequest.MAX_SEED) Long seed) {

	/** 2^53−1（JavaScript の Number.MAX_SAFE_INTEGER）。 */
	public static final long MAX_SEED = 9_007_199_254_740_991L;
}
