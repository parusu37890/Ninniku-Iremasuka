package io.github.parusu37890.ninniku.config;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * application.yaml の game.rules の調整値（詳細設計 11章）。
 * 画面だけが使う値（ポーリングの間隔、得点の知らせを出す時間）はここに入れない。
 */
@ConfigurationProperties(prefix = "game.rules")
public record GameRulesProperties(
		int baseScore,
		int soggyPenaltyPerSecond,
		int soggyPenaltyMax,
		int wrongServePenalty,
		Duration boilTime,
		Duration soggyGrace,
		Duration autoDiscardAfter,
		Duration deadlineStart,
		Duration deadlineMin,
		Duration leaveAfterOverdue,
		Duration arrivalIntervalStart,
		Duration arrivalIntervalMin,
		double arrivalJitterMin,
		double arrivalJitterMax,
		Duration rampUpTime,
		int workbenchSlots,
		Duration disconnectTimeout) {
}
