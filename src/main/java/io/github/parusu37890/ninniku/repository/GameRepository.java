package io.github.parusu37890.ninniku.repository;

import java.time.Instant;
import java.util.Optional;

import io.github.parusu37890.ninniku.domain.GameSession;

/**
 * 営業の置き場所（詳細設計 9章）。プロトタイプはメモリに置く。MVP で MySQL の実装に差し替える。
 */
public interface GameRepository {

	void save(GameSession session);

	Optional<GameSession> findById(String gameId);

	/**
	 * 最後に使われた時刻が threshold より前の営業を消す。
	 *
	 * @return 消した営業の数
	 */
	int deleteIdleSince(Instant threshold);
}
