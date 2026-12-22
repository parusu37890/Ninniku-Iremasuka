package io.github.parusu37890.ninniku.controller;

import java.net.URI;

import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;

/**
 * エラーの返事（RFC 9457 の Problem Details）に足す拡張項目 code と、人が読む detail（詳細設計 5章）。
 * ステータスだけで決まるもの（400、404、405、415、500）をここにまとめる。
 */
final class ErrorCodes {

	/** 拡張項目の名前。画面は code で判断する。 */
	static final String CODE = "code";

	private ErrorCodes() {
	}

	/** 問題の種類を特に決めないときの type（RFC 9457）。省かずに返す（詳細設計 5.1 の例）。 */
	private static final URI ABOUT_BLANK = URI.create("about:blank");

	/** ステータスに合う code と、日本語の detail を入れた ProblemDetail を作る。 */
	static ProblemDetail problemFor(HttpStatusCode status) {
		return problem(status, detailFor(status), codeFor(status));
	}

	static ProblemDetail problem(HttpStatusCode status, String detail, String code) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
		problem.setType(ABOUT_BLANK);
		problem.setProperty(CODE, code);
		return problem;
	}

	static String codeFor(HttpStatusCode status) {
		return switch (status.value()) {
			case 400 -> "INVALID_REQUEST";
			case 404 -> "NOT_FOUND";
			case 405 -> "METHOD_NOT_ALLOWED";
			case 415 -> "UNSUPPORTED_MEDIA_TYPE";
			case 500 -> "INTERNAL_ERROR";
			default -> {
				HttpStatus known = HttpStatus.resolve(status.value());
				yield known == null ? "HTTP_" + status.value() : known.name();
			}
		};
	}

	static String detailFor(HttpStatusCode status) {
		return switch (status.value()) {
			case 400 -> "リクエストの内容が正しくありません";
			case 404 -> "その URL はありません";
			case 405 -> "その URL ではこのメソッドを使えません";
			case 415 -> "本文は JSON（Content-Type: application/json）で送ってください";
			case 500 -> "サーバーで問題が起きました";
			default -> {
				HttpStatus known = HttpStatus.resolve(status.value());
				yield known == null ? "エラーが起きました" : known.getReasonPhrase();
			}
		};
	}
}
