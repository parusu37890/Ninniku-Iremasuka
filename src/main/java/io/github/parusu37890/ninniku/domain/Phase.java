package io.github.parusu37890.ninniku.domain;

/** 営業の段階（基本設計 3.3）。 */
public enum Phase {
	/** 3秒のカウントダウン中。ゲーム内の時間は止まっている。 */
	COUNTDOWN,
	/** 営業中。ゲーム内の時間が進む。 */
	RUNNING,
	/** 一時停止中。ゲーム内の時間は止まっている。 */
	PAUSED,
	/** 3アウトで終わった。 */
	GAME_OVER
}
