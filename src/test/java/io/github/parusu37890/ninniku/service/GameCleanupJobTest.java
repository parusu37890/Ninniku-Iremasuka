package io.github.parusu37890.ninniku.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import io.github.parusu37890.ninniku.domain.ClockType;
import io.github.parusu37890.ninniku.domain.MutableClock;
import io.github.parusu37890.ninniku.domain.TestRules;
import io.github.parusu37890.ninniku.repository.InMemoryGameRepository;

/** 10分使われていない営業を消す（基本設計 2.3）。 */
class GameCleanupJobTest {

	private final MutableClock clock = new MutableClock();
	private final InMemoryGameRepository repository = new InMemoryGameRepository();
	private final GameService service = new GameService(repository, TestRules.defaults(), clock);
	private final GameCleanupJob job = new GameCleanupJob(repository, clock);

	@Test
	@DisplayName("最後に使われてから10分を超えた営業を消す")
	void removesIdleGame() {
		String id = service.start(ClockType.MANUAL, 1L).gameId();
		clock.tick(600_001);

		job.removeIdleGames();

		assertThat(repository.findById(id)).isEmpty();
	}

	@Test
	@DisplayName("最後に使われてから10分たっていない営業は残す")
	void keepsRecentGame() {
		String id = service.start(ClockType.MANUAL, 1L).gameId();
		clock.tick(599_999);

		job.removeIdleGames();

		assertThat(repository.findById(id)).isPresent();
	}

	@Test
	@DisplayName("状態を取る問い合わせも「使われた」に数える")
	void pollingKeepsGame() {
		String id = service.start(ClockType.MANUAL, 1L).gameId();
		clock.tick(300_000);
		service.get(id, 0);
		clock.tick(300_001);

		job.removeIdleGames();

		assertThat(repository.findById(id)).isPresent();
	}
}
