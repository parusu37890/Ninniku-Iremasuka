package io.github.parusu37890.ninniku.dto.request;

/** 客 ID の形（詳細設計 4.2）。c のあとに1以上の数。 */
final class CustomerIds {

	static final String PATTERN = "c[1-9][0-9]{0,9}";

	private CustomerIds() {
	}
}
