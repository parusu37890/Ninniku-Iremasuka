package io.github.parusu37890.ninniku.controller;

import java.net.URI;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import io.github.parusu37890.ninniku.domain.Game;
import io.github.parusu37890.ninniku.domain.Ingredient;
import io.github.parusu37890.ninniku.dto.request.AdvanceRequest;
import io.github.parusu37890.ninniku.dto.request.AssignRequest;
import io.github.parusu37890.ninniku.dto.request.IngredientRequest;
import io.github.parusu37890.ninniku.dto.request.PauseRequest;
import io.github.parusu37890.ninniku.dto.request.PlateRequest;
import io.github.parusu37890.ninniku.dto.request.ServeRequest;
import io.github.parusu37890.ninniku.dto.request.StartGameRequest;
import io.github.parusu37890.ninniku.dto.response.GameStateResponse;
import io.github.parusu37890.ninniku.service.GameService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

/**
 * 営業の API（詳細設計 4章）。URL に「何に対する操作か」を、本文に「どうするか」を書く。
 * 入力の誤りは Bean Validation で 400 にし（5.2 の手順2）、そのあとは GameService に任せる。
 */
@RestController
@RequestMapping("/api/games")
public class GameController {

	private final GameService gameService;

	public GameController(GameService gameService) {
		this.gameService = gameService;
	}

	/** 営業を始める。201 Created と、Location に営業の URL を返す。 */
	@PostMapping
	public ResponseEntity<GameStateResponse> start(@RequestBody(required = false) @Valid StartGameRequest request) {
		GameStateResponse state = request == null
				? gameService.start(null, null)
				: gameService.start(request.clock(), request.seed());
		return ResponseEntity.created(URI.create("/api/games/" + state.gameId())).body(state);
	}

	@GetMapping("/{gameId}")
	public GameStateResponse get(@PathVariable String gameId,
			@RequestParam(defaultValue = "0") @Min(0) long since) {
		return gameService.get(gameId, since);
	}

	@PostMapping("/{gameId}/pause")
	public GameStateResponse pause(@PathVariable String gameId, @RequestBody @Valid PauseRequest request) {
		return gameService.pause(gameId, request.reason().toPauseReason());
	}

	@PostMapping("/{gameId}/resume")
	public GameStateResponse resume(@PathVariable String gameId) {
		return gameService.resume(gameId);
	}

	@PostMapping("/{gameId}/advance")
	public GameStateResponse advance(@PathVariable String gameId, @RequestBody @Valid AdvanceRequest request) {
		return gameService.advance(gameId, request.ms());
	}

	@PostMapping("/{gameId}/zarus/{no}/boil")
	public GameStateResponse boil(@PathVariable String gameId,
			@PathVariable @Min(1) @Max(Game.ZARU_COUNT) int no) {
		return gameService.boil(gameId, no);
	}

	@PostMapping("/{gameId}/zarus/{no}/plate")
	public GameStateResponse plate(@PathVariable String gameId,
			@PathVariable @Min(1) @Max(Game.ZARU_COUNT) int no,
			@RequestBody @Valid PlateRequest request) {
		return gameService.plate(gameId, no, request.bowl(), request.customerId());
	}

	@DeleteMapping("/{gameId}/zarus/{no}")
	public GameStateResponse discardNoodle(@PathVariable String gameId,
			@PathVariable @Min(1) @Max(Game.ZARU_COUNT) int no) {
		return gameService.discardNoodle(gameId, no);
	}

	@PutMapping("/{gameId}/bowls/{no}/ingredients/{ingredient}")
	public GameStateResponse putIngredient(@PathVariable String gameId, @PathVariable @Min(1) int no,
			@PathVariable Ingredient ingredient, @RequestBody @Valid IngredientRequest request) {
		return gameService.putIngredient(gameId, no, ingredient, request.amount());
	}

	@PostMapping("/{gameId}/bowls/{no}/assign")
	public GameStateResponse assignBowl(@PathVariable String gameId, @PathVariable @Min(1) int no,
			@RequestBody @Valid AssignRequest request) {
		return gameService.assignBowl(gameId, no, request.customerId());
	}

	@PostMapping("/{gameId}/bowls/{no}/serve")
	public GameStateResponse serve(@PathVariable String gameId, @PathVariable @Min(1) int no,
			@RequestBody @Valid ServeRequest request) {
		return gameService.serve(gameId, no, request.customerId());
	}

	@DeleteMapping("/{gameId}/bowls/{no}")
	public GameStateResponse discardBowl(@PathVariable String gameId, @PathVariable @Min(1) int no) {
		return gameService.discardBowl(gameId, no);
	}
}
