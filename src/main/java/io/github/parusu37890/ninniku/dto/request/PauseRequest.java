package io.github.parusu37890.ninniku.dto.request;

import io.github.parusu37890.ninniku.domain.PauseReason;
import jakarta.validation.constraints.NotNull;

/**
 * 一時停止（詳細設計 4.2）。DISCONNECTED はサーバーが自分で決めるので、画面からは送れない（5.3 で 400）。
 */
public record PauseRequest(@NotNull Reason reason) {

	/** 画面から送れる一時停止の理由。 */
	public enum Reason {
		MANUAL(PauseReason.MANUAL),
		HIDDEN(PauseReason.HIDDEN);

		private final PauseReason pauseReason;

		Reason(PauseReason pauseReason) {
			this.pauseReason = pauseReason;
		}

		public PauseReason toPauseReason() {
			return pauseReason;
		}
	}
}
