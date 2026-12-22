package io.github.parusu37890.ninniku.domain;

/** テストで使う GameRules。値は詳細設計 11章の初期値と同じ。 */
public final class TestRules {

	private TestRules() {
	}

	public static GameRules defaults() {
		return new GameRules(
				100, 5, 75, 50,
				20_000, 15_000, 30_000,
				90_000, 45_000, 15_000,
				20_000, 6_000, 0.7, 1.3,
				300_000, 4, 2_000);
	}
}
