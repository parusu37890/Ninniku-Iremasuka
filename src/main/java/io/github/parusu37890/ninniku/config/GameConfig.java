package io.github.parusu37890.ninniku.config;

import java.time.Clock;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

import io.github.parusu37890.ninniku.domain.GameRules;

/**
 * ゲームの部品の Bean。
 * 時計（Clock）を Bean にしておくと、テストで好きな時計に差し替えられる（詳細設計 9章）。
 */
@Configuration
@EnableScheduling
public class GameConfig {

	@Bean
	public Clock clock() {
		return Clock.systemUTC();
	}

	@Bean
	public GameRules gameRules(GameRulesProperties properties) {
		return properties.toGameRules();
	}
}
