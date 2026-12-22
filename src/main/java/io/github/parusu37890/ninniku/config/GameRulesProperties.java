package io.github.parusu37890.ninniku.config;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

import io.github.parusu37890.ninniku.domain.GameRules;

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

	/** ゲームのルール（domain）に渡す形に詰め替える。時間はミリ秒の整数にする。 */
	public GameRules toGameRules() {
		return new GameRules(
				baseScore,
				soggyPenaltyPerSecond,
				soggyPenaltyMax,
				wrongServePenalty,
				millis(boilTime),
				millis(soggyGrace),
				millis(autoDiscardAfter),
				millis(deadlineStart),
				millis(deadlineMin),
				millis(leaveAfterOverdue),
				millis(arrivalIntervalStart),
				millis(arrivalIntervalMin),
				arrivalJitterMin,
				arrivalJitterMax,
				millis(rampUpTime),
				workbenchSlots,
				millis(disconnectTimeout));
	}

	private static int millis(Duration duration) {
		// int に収まらないほど大きい値なら、黙って切り詰めずに例外にする
		return Math.toIntExact(duration.toMillis());
	}
}
