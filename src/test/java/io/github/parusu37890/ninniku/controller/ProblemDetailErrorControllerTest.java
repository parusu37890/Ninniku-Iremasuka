package io.github.parusu37890.ninniku.controller;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;

import jakarta.servlet.RequestDispatcher;

/** Spring MVC の外で起きたエラーも、同じ形で返す（詳細設計 5.1）。 */
class ProblemDetailErrorControllerTest {

	private final ProblemDetailErrorController controller = new ProblemDetailErrorController();

	@Test
	@DisplayName("コンテナーが渡したステータスと、それに合う code を返す")
	void usesStatusFromContainer() {
		MockHttpServletRequest request = new MockHttpServletRequest();
		request.setAttribute(RequestDispatcher.ERROR_STATUS_CODE, 404);

		ResponseEntity<ProblemDetail> response = controller.error(request);

		assertThat(response.getStatusCode().value()).isEqualTo(404);
		assertThat(response.getBody().getProperties()).containsEntry("code", "NOT_FOUND");
	}

	@Test
	@DisplayName("ステータスが分からなければ 500 INTERNAL_ERROR")
	void unknownStatus() {
		ResponseEntity<ProblemDetail> response = controller.error(new MockHttpServletRequest());

		assertThat(response.getStatusCode().value()).isEqualTo(500);
		assertThat(response.getBody().getProperties()).containsEntry("code", "INTERNAL_ERROR");
	}
}
