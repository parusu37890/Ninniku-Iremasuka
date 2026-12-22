package io.github.parusu37890.ninniku.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 時間とともに難しくする計算（詳細設計 7章、受け入れ条件 3）。 */
class DifficultyTest {

	private final GameRules rules = TestRules.defaults();

	@Test
	@DisplayName("提供期限は、営業の始めは90秒")
	void deadlineAtStart() {
		assertThat(Difficulty.deadlineMs(rules, 0)).isEqualTo(90_000);
	}

	@Test
	@DisplayName("提供期限は、5分かけて直線的に縮む（2分30秒で67.5秒）")
	void deadlineShrinksLinearly() {
		assertThat(Difficulty.deadlineMs(rules, 150_000)).isEqualTo(67_500);
	}

	@Test
	@DisplayName("提供期限は、5分を過ぎたら45秒のまま")
	void deadlineStopsAtMinimum() {
		assertThat(Difficulty.deadlineMs(rules, 300_000)).isEqualTo(45_000);
		assertThat(Difficulty.deadlineMs(rules, 600_000)).isEqualTo(45_000);
	}

	@Test
	@DisplayName("提供期限は、100ミリ秒単位に切り捨てる（1秒で 89,850 → 89,800）")
	void deadlineIsFlooredToTick() {
		assertThat(Difficulty.deadlineMs(rules, 1_000)).isEqualTo(89_800);
	}

	@Test
	@DisplayName("提供期限は、割り切れない時刻でも小数の誤差で1刻みぶん短くならない（1分40秒でちょうど75秒）")
	void deadlineHasNoRoundingError() {
		assertThat(Difficulty.deadlineMs(rules, 100_000)).isEqualTo(75_000);
	}

	@Test
	@DisplayName("来店の基準の間隔は、20秒から5分かけて6秒まで縮む")
	void baseArrivalIntervalShrinks() {
		assertThat(Difficulty.baseArrivalIntervalMs(rules, 0)).isEqualTo(20_000);
		assertThat(Difficulty.baseArrivalIntervalMs(rules, 150_000)).isEqualTo(13_000);
		assertThat(Difficulty.baseArrivalIntervalMs(rules, 300_000)).isEqualTo(6_000);
		assertThat(Difficulty.baseArrivalIntervalMs(rules, 900_000)).isEqualTo(6_000);
	}

	@Test
	@DisplayName("100ミリ秒単位の切り捨ては、小数の誤差で1刻みぶん切り捨てすぎない")
	void floorToTickToleratesRoundingError() {
		assertThat(Difficulty.floorToTick(20_000 * 0.7)).isEqualTo(14_000);
		assertThat(Difficulty.floorToTick(14_099.9)).isEqualTo(14_000);
	}
}
