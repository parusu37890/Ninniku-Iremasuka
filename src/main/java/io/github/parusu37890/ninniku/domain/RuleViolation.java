package io.github.parusu37890.ninniku.domain;

/**
 * ルールに合わない操作（詳細設計 5.3 の 409）。ApiExceptionHandler がエラーの返事に変える。
 */
public class RuleViolation extends RuntimeException {

	/** エラーのコードと、画面に出す説明（detail）。 */
	public enum Code {
		NOT_RUNNING("一時停止中です"),
		GAME_OVER("営業は終わりました"),
		CLOCK_NOT_MANUAL("手動の時計の営業ではありません"),
		ZARU_IN_USE("ざるが空いていません"),
		ZARU_EMPTY("ざるに麺がありません"),
		NOT_BOILED("ゆで時間が足りません"),
		BOWL_IN_USE("丼にもう麺が入っています"),
		NO_NOODLES("丼に麺が入っていません"),
		NO_CUSTOMER("先にお客さんを選んでください"),
		BOWL_ASSIGNED("その丼はもうお客さんが決まっています"),
		CUSTOMER_NOT_SEATED("そのお客さんはもういません"),
		ALREADY_HAS_BOWL("そのお客さんの丼はもうあります");

		private final String detail;

		Code(String detail) {
			this.detail = detail;
		}

		public String detail() {
			return detail;
		}
	}

	private final Code code;

	public RuleViolation(Code code) {
		super(code.detail());
		this.code = code;
	}

	public Code code() {
		return code;
	}
}
