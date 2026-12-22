package io.github.parusu37890.ninniku.domain;

/**
 * 出来事（詳細設計 3.6）。すべての種類で同じ形にし、当てはまらない項目は null にする。
 *
 * @param seq        出来事の番号。1から振る
 * @param gameTimeMs 出来事が起きた刻みの終わりの時刻
 */
public record GameEvent(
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
}
