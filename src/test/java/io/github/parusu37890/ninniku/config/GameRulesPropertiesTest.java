package io.github.parusu37890.ninniku.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
class GameRulesPropertiesTest {

	@Autowired
	private GameRulesProperties rules;

	@Test
	@DisplayName("application.yaml の game.rules の項目が、すべて読み込まれている")
	void allRulesAreLoaded() {
		// yml の項目名を打ち間違えると、エラーにならずに 0 や null のまま動いてしまう。
		// 値そのものは試遊のあとに変えるので、ここでは「入っているか」だけを確かめる。
		assertThat(rules).hasNoNullFieldsOrProperties();

		assertThat(rules.baseScore()).isPositive();
		assertThat(rules.soggyPenaltyPerSecond()).isPositive();
		assertThat(rules.soggyPenaltyMax()).isPositive();
		assertThat(rules.wrongServePenalty()).isPositive();
		assertThat(rules.arrivalJitterMin()).isPositive();
		assertThat(rules.arrivalJitterMax()).isPositive();
		assertThat(rules.workbenchSlots()).isPositive();
	}
}
