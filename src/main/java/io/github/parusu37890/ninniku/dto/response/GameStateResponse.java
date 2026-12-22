package io.github.parusu37890.ninniku.dto.response;

import java.util.List;

import io.github.parusu37890.ninniku.domain.ClockType;
import io.github.parusu37890.ninniku.domain.Game;
import io.github.parusu37890.ninniku.domain.GameEvent;
import io.github.parusu37890.ninniku.domain.GameSession;
import io.github.parusu37890.ninniku.domain.PauseReason;
import io.github.parusu37890.ninniku.domain.Phase;

/**
 * 営業の状態（詳細設計 3.2）。domain のクラスをそのまま出さず、この形に写して返す。
 * 当てはまらない項目は null で残し、省かない（3.1）。
 */
public record GameStateResponse(
		String gameId,
		ClockType clock,
		long seed,
		RulesResponse rules,
		Phase phase,
		PauseReason pauseReason,
		Integer countdownRemainingMs,
		long gameTimeMs,
		int score,
		int servedCount,
		int outs,
		List<SeatResponse> seats,
		List<ZaruResponse> zarus,
		List<BowlResponse> bowls,
		long lastEventSeq,
		List<EventResponse> events,
		ResultResponse result) {

	/**
	 * 営業の今の状態を写す。
	 *
	 * @param events 返す出来事。操作の返事では null（詳細設計 4.2）
	 */
	public static GameStateResponse of(GameSession session, List<GameEvent> events) {
		Game game = session.game();
		return new GameStateResponse(
				session.id(),
				session.clockType(),
				session.seed(),
				RulesResponse.of(game.rules()),
				game.phase(),
				game.pauseReason(),
				game.phase() == Phase.COUNTDOWN ? game.countdownRemainingMs() : null,
				game.gameTimeMs(),
				game.score(),
				game.servedCount(),
				game.outs(),
				game.seats().stream().map(SeatResponse::of).toList(),
				game.zarus().stream().map(ZaruResponse::of).toList(),
				game.bowls().stream().map(BowlResponse::of).toList(),
				game.lastEventSeq(),
				events == null ? null : events.stream().map(EventResponse::of).toList(),
				ResultResponse.of(game.result()));
	}
}
