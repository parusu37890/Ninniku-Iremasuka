package io.github.parusu37890.ninniku.dto.response;

import io.github.parusu37890.ninniku.domain.DiscardReason;
import io.github.parusu37890.ninniku.domain.EventType;
import io.github.parusu37890.ninniku.domain.GameEvent;

/** 出来事（詳細設計 3.6）。すべての種類で同じ形にし、当てはまらない項目は null。 */
public record EventResponse(
		long seq,
		long gameTimeMs,
		EventType type,
		Integer points,
		String customerId,
		String noodleId,
		Integer zaru,
		Integer bowl,
		Integer seat,
		DiscardReason reason) {

	static EventResponse of(GameEvent event) {
		return new EventResponse(event.seq(), event.gameTimeMs(), event.type(), event.points(),
				event.customerId(), event.noodleId(), event.zaru(), event.bowl(), event.seat(), event.reason());
	}
}
