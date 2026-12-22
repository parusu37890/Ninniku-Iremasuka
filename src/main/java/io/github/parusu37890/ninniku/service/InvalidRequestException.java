package io.github.parusu37890.ninniku.service;

/**
 * Bean Validation では確かめられない入力の誤り（詳細設計 5.3 の 400 INVALID_REQUEST）。
 * 丼の番号が作業台の枠の数を超えている、具材に合わない量、など。
 */
public class InvalidRequestException extends RuntimeException {

	public InvalidRequestException(String message) {
		super(message);
	}
}
