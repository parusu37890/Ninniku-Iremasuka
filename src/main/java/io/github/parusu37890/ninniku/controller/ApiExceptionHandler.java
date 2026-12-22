package io.github.parusu37890.ninniku.controller;

import java.util.List;
import java.util.stream.Stream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import io.github.parusu37890.ninniku.domain.RuleViolation;
import io.github.parusu37890.ninniku.service.GameNotFoundException;
import io.github.parusu37890.ninniku.service.InvalidRequestException;

/**
 * 例外をエラーの返事に変える（詳細設計 5章）。
 * Spring MVC 自身の例外（404、405、415、400 など）は ResponseEntityExceptionHandler が受け、
 * handleExceptionInternal でこのプロジェクトの形（code と日本語の detail）にそろえる。
 */
@RestControllerAdvice
public class ApiExceptionHandler extends ResponseEntityExceptionHandler {

	private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

	/** ルール違反は 409。detail は画面が知らせの欄にそのまま出す（5.3）。 */
	@ExceptionHandler(RuleViolation.class)
	public ProblemDetail handleRuleViolation(RuleViolation violation) {
		return ErrorCodes.problem(HttpStatus.CONFLICT, violation.code().detail(), violation.code().name());
	}

	@ExceptionHandler(GameNotFoundException.class)
	public ProblemDetail handleGameNotFound(GameNotFoundException exception) {
		return ErrorCodes.problem(HttpStatus.NOT_FOUND, "営業が見つかりません", "GAME_NOT_FOUND");
	}

	@ExceptionHandler(InvalidRequestException.class)
	public ProblemDetail handleInvalidRequest(InvalidRequestException exception) {
		ProblemDetail problem = ErrorCodes.problemFor(HttpStatus.BAD_REQUEST);
		problem.setDetail(ErrorCodes.detailFor(HttpStatus.BAD_REQUEST) + "（" + exception.getMessage() + "）");
		return problem;
	}

	/** 思いがけない例外は 500。detail に中身を書かず、詳しいことはログにだけ残す（5.3）。 */
	@ExceptionHandler(Exception.class)
	public ProblemDetail handleUnexpected(Exception exception) {
		log.error("処理できない例外が起きました", exception);
		return ErrorCodes.problemFor(HttpStatus.INTERNAL_SERVER_ERROR);
	}

	@Override
	protected ResponseEntity<Object> handleExceptionInternal(Exception ex, Object body, HttpHeaders headers,
			HttpStatusCode statusCode, WebRequest request) {
		ProblemDetail problem = ErrorCodes.problemFor(statusCode);
		String fields = invalidFields(ex);
		if (statusCode.value() == 400 && !fields.isEmpty()) {
			problem.setDetail(problem.getDetail() + "（" + fields + "）");
		}
		return super.handleExceptionInternal(ex, problem, headers, statusCode, request);
	}

	/** 入力の確認で引っかかった項目の名前を並べる。curl で試すときに、どこが悪いか分かるようにする。 */
	private static String invalidFields(Exception ex) {
		Stream<String> names = switch (ex) {
			case MethodArgumentNotValidException e -> e.getBindingResult().getFieldErrors().stream()
					.map(FieldError::getField);
			case HandlerMethodValidationException e -> e.getAllErrors().stream()
					.map(ApiExceptionHandler::nameOf);
			default -> Stream.empty();
		};
		List<String> list = names.distinct().toList();
		return String.join("、", list);
	}

	private static String nameOf(MessageSourceResolvable error) {
		if (error instanceof FieldError fieldError) {
			return fieldError.getField();
		}
		String[] codes = error.getCodes();
		if (codes != null && codes.length > 0) {
			// 例: "Min.gameController#boil.no" の最後の部分
			String code = codes[0];
			return code.substring(code.lastIndexOf('.') + 1);
		}
		return "";
	}
}
