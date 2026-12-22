package io.github.parusu37890.ninniku.service;

import java.time.Clock;
import java.time.Duration;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import io.github.parusu37890.ninniku.repository.GameRepository;

/**
 * 1分ごとに、10分使われていない営業を消す（基本設計 2.3、詳細設計 9章）。
 * 「使われた」には状態を取る問い合わせも含むので、画面を開いている営業は消えない。
 */
@Component
public class GameCleanupJob {

	/** これだけ使われていない営業を消す。ゲームの面白さに関わらないので調整値にはしない（基本設計 9章）。 */
	static final Duration IDLE_TIMEOUT = Duration.ofMinutes(10);

	private static final Logger log = LoggerFactory.getLogger(GameCleanupJob.class);

	private final GameRepository repository;
	private final Clock clock;

	public GameCleanupJob(GameRepository repository, Clock clock) {
		this.repository = repository;
		this.clock = clock;
	}

	@Scheduled(fixedRate = 60_000, initialDelay = 60_000)
	public void removeIdleGames() {
		int removed = repository.deleteIdleSince(clock.instant().minus(IDLE_TIMEOUT));
		if (removed > 0) {
			log.info("使われていない営業を {} 件消しました", removed);
		}
	}
}
