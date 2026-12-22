package io.github.parusu37890.ninniku.dto.response;

import io.github.parusu37890.ninniku.domain.GameRules;

/** 画面がバーや目盛りを描くのに使う調整値（詳細設計 3.2）。営業のあいだ変わらない。 */
public record RulesResponse(int boilMs, int soggyGraceMs, int autoDiscardMs, int leaveAfterOverdueMs) {

	static RulesResponse of(GameRules rules) {
		return new RulesResponse(rules.boilMs(), rules.soggyGraceMs(), rules.autoDiscardMs(),
				rules.leaveAfterOverdueMs());
	}
}
