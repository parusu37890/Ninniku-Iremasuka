package io.github.parusu37890.ninniku.service;

/** 営業が見つからない（詳細設計 5.3 の 404 GAME_NOT_FOUND）。片付けられた営業も含む。 */
public class GameNotFoundException extends RuntimeException {

	public GameNotFoundException(String gameId) {
		super("営業が見つかりません: " + gameId);
	}
}
