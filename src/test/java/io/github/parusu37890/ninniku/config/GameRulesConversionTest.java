package io.github.parusu37890.ninniku.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import io.github.parusu37890.ninniku.domain.GameRules;

class GameRulesConversionTest {

	/** 詳細設計 11章の初期値と同じ値の GameRulesProperties。 */
	private GameRulesProperties properties() {
		return new GameRulesProperties(
				100, 5, 75, 50,
				Duration.ofSeconds(20),
				Duration.ofSeconds(15),
				Duration.ofSeconds(30),
				Duration.ofSeconds(90),
				Duration.ofSeconds(45),
				Duration.ofSeconds(15),
				Duration.ofSeconds(20),
				Duration.ofSeconds(6),
				0.7, 1.3,
				Duration.ofMinutes(5),
				4,
				Duration.ofSeconds(2));
	}

	@Test
	@DisplayName("時間の値は、ミリ秒の整数に変わる")
	void durationsBecomeMillis() {
		GameRules rules = properties().toGameRules();

		assertThat(rules.boilMs()).isEqualTo(20_000);
		assertThat(rules.soggyGraceMs()).isEqualTo(15_000);
		assertThat(rules.autoDiscardMs()).isEqualTo(30_000);
		assertThat(rules.deadlineStartMs()).isEqualTo(90_000);
		assertThat(rules.deadlineMinMs()).isEqualTo(45_000);
		assertThat(rules.leaveAfterOverdueMs()).isEqualTo(15_000);
		assertThat(rules.arrivalIntervalStartMs()).isEqualTo(20_000);
		assertThat(rules.arrivalIntervalMinMs()).isEqualTo(6_000);
		assertThat(rules.rampUpMs()).isEqualTo(300_000);
		assertThat(rules.disconnectTimeoutMs()).isEqualTo(2_000);
	}

	@Test
	@DisplayName("点数・個数・ばらつきの値は、そのまま渡る")
	void numbersArePassedThrough() {
		GameRules rules = properties().toGameRules();

		assertThat(rules.baseScore()).isEqualTo(100);
		assertThat(rules.soggyPenaltyPerSecond()).isEqualTo(5);
		assertThat(rules.soggyPenaltyMax()).isEqualTo(75);
		assertThat(rules.wrongServePenalty()).isEqualTo(50);
		assertThat(rules.arrivalJitterMin()).isEqualTo(0.7);
		assertThat(rules.arrivalJitterMax()).isEqualTo(1.3);
		assertThat(rules.workbenchSlots()).isEqualTo(4);
	}
}
