package io.github.parusu37890.ninniku.repository;

import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.stereotype.Repository;

import io.github.parusu37890.ninniku.domain.GameSession;

/** 営業をメモリに置く（基本設計 2.3）。サーバーを止めると消える。 */
@Repository
public class InMemoryGameRepository implements GameRepository {

	private final Map<String, GameSession> sessions = new ConcurrentHashMap<>();

	@Override
	public void save(GameSession session) {
		sessions.put(session.id(), session);
	}

	@Override
	public Optional<GameSession> findById(String gameId) {
		return Optional.ofNullable(sessions.get(gameId));
	}

	@Override
	public int deleteIdleSince(Instant threshold) {
		int before = sessions.size();
		sessions.values().removeIf(session -> session.lastAccessedAt().isBefore(threshold));
		return before - sessions.size();
	}
}
