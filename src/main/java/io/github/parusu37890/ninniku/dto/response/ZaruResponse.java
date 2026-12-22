package io.github.parusu37890.ninniku.dto.response;

import io.github.parusu37890.ninniku.domain.Zaru;
import io.github.parusu37890.ninniku.domain.ZaruState;

/** ざる（詳細設計 3.4）。状態に当てはまらない項目は null。 */
public record ZaruResponse(
		int no,
		ZaruState state,
		String noodleId,
		Integer boilRemainingMs,
		Integer boiledElapsedMs) {

	static ZaruResponse of(Zaru zaru) {
		ZaruState state = zaru.state();
		boolean boiled = state == ZaruState.READY || state == ZaruState.SOGGY;
		return new ZaruResponse(
				zaru.no(),
				state,
				zaru.noodleId(),
				state == ZaruState.BOILING ? zaru.boilRemainingMs() : null,
				boiled ? zaru.boiledElapsedMs() : null);
	}
}
