package io.github.parusu37890.ninniku.service;

import java.time.Clock;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;

import org.springframework.stereotype.Service;

import io.github.parusu37890.ninniku.domain.Amount;
import io.github.parusu37890.ninniku.domain.ClockType;
import io.github.parusu37890.ninniku.domain.Game;
import io.github.parusu37890.ninniku.domain.GameRules;
import io.github.parusu37890.ninniku.domain.GameSession;
import io.github.parusu37890.ninniku.domain.Ingredient;
import io.github.parusu37890.ninniku.domain.PauseReason;
import io.github.parusu37890.ninniku.domain.RandomCustomerSource;
import io.github.parusu37890.ninniku.domain.TimeKeeper;
import io.github.parusu37890.ninniku.dto.request.StartGameRequest;
import io.github.parusu37890.ninniku.dto.response.GameStateResponse;
import io.github.parusu37890.ninniku.repository.GameRepository;

/**
 * 営業を探し、営業ごとに鍵をかけて1件ずつ処理する（詳細設計 9章）。
 * 処理の順番は詳細設計 5.2 のとおり: 入力の誤り（400）は Controller と、ここの最初で調べる。
 * 営業が見つかったら時間を進め（6.3）、そのあとで時計の種類・段階・ルールを domain が調べる。
 * domain が操作を断っても、進めた時間は戻さない。
 */
@Service
public class GameService {

	private final GameRepository repository;
	private final GameRules rules;
	private final Clock clock;

	public GameService(GameRepository repository, GameRules rules, Clock clock) {
		this.repository = repository;
		this.rules = rules;
		this.clock = clock;
	}

	/** 営業を始める。時計の種類を省略したら実時間、シードを省略したらサーバーが選ぶ。 */
	public GameStateResponse start(ClockType clockType, Long seed) {
		ClockType type = clockType == null ? ClockType.REAL : clockType;
		long actualSeed = seed == null
				? ThreadLocalRandom.current().nextLong(StartGameRequest.MAX_SEED + 1)
				: seed;
		Game game = new Game(rules, new RandomCustomerSource(rules, actualSeed));
		GameSession session = new GameSession(UUID.randomUUID().toString(), actualSeed, game,
				new TimeKeeper(type, clock, rules), clock.instant());
		repository.save(session);
		synchronized (session) {
			return GameStateResponse.of(session, null);
		}
	}

	/** 状態を取る。出来事は番号が since より大きいものを返す。 */
	public GameStateResponse get(String gameId, long since) {
		GameSession session = find(gameId);
		synchronized (session) {
			catchUp(session);
			return GameStateResponse.of(session, session.game().eventsSince(since));
		}
	}

	public GameStateResponse pause(String gameId, PauseReason reason) {
		return operate(gameId, session -> session.game().pause(reason));
	}

	public GameStateResponse resume(String gameId) {
		return operate(gameId, session -> session.game().resume());
	}

	/** 時間を進める。実時間の営業なら CLOCK_NOT_MANUAL。 */
	public GameStateResponse advance(String gameId, long ms) {
		return operate(gameId, session -> session.timeKeeper().advanceManually(session.game(), ms));
	}

	public GameStateResponse boil(String gameId, int zaruNo) {
		return operate(gameId, session -> session.game().boil(zaruNo));
	}

	public GameStateResponse discardNoodle(String gameId, int zaruNo) {
		return operate(gameId, session -> session.game().discardNoodle(zaruNo));
	}

	/** 麺を丼に入れて、客にひも付ける。丼の番号が作業台の枠の数を超えていたら 400。 */
	public GameStateResponse plate(String gameId, int zaruNo, int bowlNo, String customerId) {
		requireBowlNo(bowlNo, "bowl");
		return operate(gameId, session -> session.game().plate(zaruNo, bowlNo, customerId));
	}

	/**
	 * 具材を入れる・直す・外す。丼の番号の範囲と、具材に合う量か（NASHI はどの具材にも合う）を、
	 * 営業を探す前に調べて 400 にする（詳細設計 5.2 の手順2、5.3）。
	 */
	public GameStateResponse putIngredient(String gameId, int bowlNo, Ingredient ingredient, Amount amount) {
		requireBowlNo(bowlNo, "no");
		if (amount != Amount.NASHI && !ingredient.accepts(amount)) {
			throw new InvalidRequestException("amount");
		}
		return operate(gameId, session -> session.game().putIngredient(bowlNo, ingredient, amount));
	}

	/** 客なしの丼を客にひも付ける（NIN-64）。丼の番号の範囲は営業を探す前に調べる。 */
	public GameStateResponse assignBowl(String gameId, int bowlNo, String customerId) {
		requireBowlNo(bowlNo, "no");
		return operate(gameId, session -> session.game().assignBowl(bowlNo, customerId));
	}

	/** 丼を客に出す。丼の番号の範囲は営業を探す前に調べる。 */
	public GameStateResponse serve(String gameId, int bowlNo, String customerId) {
		requireBowlNo(bowlNo, "no");
		return operate(gameId, session -> session.game().serve(bowlNo, customerId));
	}

	/** 丼を捨てる。丼の番号の範囲は営業を探す前に調べる。 */
	public GameStateResponse discardBowl(String gameId, int bowlNo) {
		requireBowlNo(bowlNo, "no");
		return operate(gameId, session -> session.game().discardBowl(bowlNo));
	}

	/** 丼の番号は1〜作業台の枠の数（調整値）。営業を探す前に調べる（詳細設計 5.2 の手順2）。 */
	private void requireBowlNo(int bowlNo, String field) {
		if (bowlNo < 1 || bowlNo > rules.workbenchSlots()) {
			throw new InvalidRequestException(field);
		}
	}

	/** 営業を探して鍵をかけ、時間を進めてから操作し、操作後の状態を返す（出来事は null）。 */
	private GameStateResponse operate(String gameId, Consumer<GameSession> operation) {
		GameSession session = find(gameId);
		synchronized (session) {
			catchUp(session);
			operation.accept(session);
			return GameStateResponse.of(session, null);
		}
	}

	private GameSession find(String gameId) {
		return repository.findById(gameId).orElseThrow(() -> new GameNotFoundException(gameId));
	}

	/** 使われた時刻を記録し、実時間の営業なら前回からの経過時間ぶん進める。 */
	private void catchUp(GameSession session) {
		session.touch(clock.instant());
		session.timeKeeper().catchUp(session.game());
	}
}
