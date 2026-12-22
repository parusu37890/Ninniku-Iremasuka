package io.github.parusu37890.ninniku.dto.response;

import java.util.LinkedHashMap;
import java.util.Map;

import io.github.parusu37890.ninniku.domain.GameResult;

/**
 * 営業が終わったときの結果（詳細設計 3.7）。
 * penalties の項目名は失点の理由（出来事の名前から _PENALTY を外したもの）。0回の項目も入れる。
 */
public record ResultResponse(int baseTotal, Map<String, PenaltyResponse> penalties, Map<String, Integer> outs) {

	/** 失点の内訳。points は負の数（減点がなければ0）。 */
	public record PenaltyResponse(int count, int points) {
	}

	/** 終わる前（result が null）なら null を返す。 */
	static ResultResponse of(GameResult result) {
		if (result == null) {
			return null;
		}
		Map<String, PenaltyResponse> penalties = new LinkedHashMap<>();
		penalties.put("NOODLE_SOGGY",
				new PenaltyResponse(result.noodleSoggy().count(), result.noodleSoggy().points()));
		penalties.put("SERVE_WRONG",
				new PenaltyResponse(result.serveWrong().count(), result.serveWrong().points()));
		Map<String, Integer> outs = new LinkedHashMap<>();
		outs.put("DEADLINE", result.deadlineOuts());
		return new ResultResponse(result.baseTotal(), penalties, outs);
	}
}
