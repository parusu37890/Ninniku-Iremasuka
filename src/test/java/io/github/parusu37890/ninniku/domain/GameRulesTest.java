package io.github.parusu37890.ninniku.domain;

import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class GameRulesTest {

	/** ゆで時間だけを変えて、ほかは詳細設計 11章の初期値で GameRules を作る。 */
	private GameRules rulesWithBoilMs(int boilMs) {
		return new GameRules(
				100, 5, 75, 50,
				boilMs, 15_000, 30_000,
				90_000, 45_000, 15_000,
				20_000, 6_000, 0.7, 1.3,
				300_000, 4, 2_000);
	}

	@Test
	@DisplayName("時間の値が100ミリ秒単位なら、作れる")
	void acceptsTimeInTicks() {
		assertThatNoException().isThrownBy(() -> rulesWithBoilMs(20_000));
	}

	@Test
	@DisplayName("時間の値が100ミリ秒単位でなければ、作れない（詳細設計 6.2）")
	void rejectsTimeNotInTicks() {
		assertThatThrownBy(() -> rulesWithBoilMs(20_050))
				.isInstanceOf(IllegalArgumentException.class);
	}
}
