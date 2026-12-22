package io.github.parusu37890.ninniku.domain;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 1つの営業。時計は持たず、「何ミリ秒進めて」と言われたぶんだけ時間を進める（詳細設計 9章）。
 * スレッドセーフではない。1つの営業を同時に操作しないのは呼び出す側（GameService）の役目。
 */
public final class Game {

	/** カウントダウンの長さ（基本設計 3.3）。 */
	static final int COUNTDOWN_MS = 3_000;
	/** 席の数（要件定義書 3.1）。 */
	public static final int SEAT_COUNT = 6;
	/** この数のアウトで営業が終わる（要件定義書 3.6）。 */
	public static final int MAX_OUTS = 3;
	/** 鍋のざるの数（要件定義書 3.2）。 */
	public static final int ZARU_COUNT = 4;
	/** 伸びの減点をする間隔。 */
	private static final int SOGGY_PENALTY_INTERVAL_MS = 1_000;

	private final GameRules rules;
	private final CustomerSource customerSource;

	private Phase phase = Phase.COUNTDOWN;
	private PauseReason pauseReason;
	private int countdownRemainingMs = COUNTDOWN_MS;
	/** 最初のカウントダウンが終わったか。終わった瞬間に最初の客を座らせる。 */
	private boolean opened;
	/** ゲーム内の時刻。最初のカウントダウンが終わった時点を0とし、RUNNING の間だけ増える。 */
	private long gameTimeMs;
	/** 100ミリ秒に満たず、次に繰り越す時間。 */
	private int carryMs;

	/** 席。添え字0が席1。空席は null。 */
	private final Customer[] seats = new Customer[SEAT_COUNT];
	/** 次の客が来るゲーム内の時刻。 */
	private long nextArrivalAtMs;
	/** 最後に振った客の通し番号。 */
	private int lastCustomerNo;

	/** ざる1〜4。 */
	private final List<Zaru> zarus = new ArrayList<>();
	/** 最後に振った麺の通し番号。 */
	private int lastNoodleNo;
	/** 作業台の丼。枠の数は調整値（要件定義書 3.3）。 */
	private final List<Bowl> bowls = new ArrayList<>();

	private int score;
	private int servedCount;
	private int outs;

	private final List<GameEvent> events = new ArrayList<>();

	public Game(GameRules rules, CustomerSource customerSource) {
		this.rules = rules;
		this.customerSource = customerSource;
		for (int no = 1; no <= ZARU_COUNT; no++) {
			zarus.add(new Zaru(no));
		}
		for (int no = 1; no <= rules.workbenchSlots(); no++) {
			bowls.add(new Bowl(no));
		}
	}

	// ---- 時間を進める ----

	/**
	 * 時間を進める。100ミリ秒ずつ刻んで処理し、端数は次に繰り越す（基本設計 3.1）。
	 * 一時停止中と終わった営業では何もしない（基本設計 8.5）。
	 */
	public void advance(long elapsedMs) {
		if (elapsedMs < 0) {
			throw new IllegalArgumentException("経過時間が負です: " + elapsedMs);
		}
		if (phase == Phase.PAUSED || phase == Phase.GAME_OVER) {
			return;
		}
		long total = carryMs + elapsedMs;
		long ticks = total / GameRules.TICK_MS;
		carryMs = (int) (total % GameRules.TICK_MS);

		for (long i = 0; i < ticks; i++) {
			if (phase == Phase.COUNTDOWN) {
				countdownTick();
			} else if (phase == Phase.RUNNING) {
				gameTick();
			} else {
				// 刻みの途中で終わった（3アウト）。残りの時間は捨てる。
				carryMs = 0;
				return;
			}
		}
	}

	/** カウントダウンを1刻み進める。0になったら営業中にする（詳細設計 6.2）。 */
	private void countdownTick() {
		countdownRemainingMs -= GameRules.TICK_MS;
		if (countdownRemainingMs > 0) {
			return;
		}
		phase = Phase.RUNNING;
		if (!opened) {
			opened = true;
			// 最初の客は、営業中になった瞬間（ゲーム内の時刻0）に、刻みの外で座らせる。
			customerArrives();
		}
	}

	/** 営業中の1刻み（詳細設計 6.1）。 */
	private void gameTick() {
		// 0. 時刻を進める
		gameTimeMs += GameRules.TICK_MS;
		// 1. ざる（1→4）: ゆで上がり、伸びの減点、自動で捨てる
		for (Zaru zaru : zarus) {
			zaruTick(zaru);
		}
		// 2. 席にいる客の期限を減らす。3アウト目が出たら、この刻みの残りはやめる。
		countDownDeadlines();
		if (phase == Phase.GAME_OVER) {
			return;
		}
		// 3. 来店
		if (gameTimeMs >= nextArrivalAtMs) {
			customerArrives();
		}
	}

	// ---- ざる ----

	/** ざるを1刻み進める（詳細設計 6.2）。 */
	private void zaruTick(Zaru zaru) {
		switch (zaru.state()) {
			case EMPTY -> {
				// 何もしない
			}
			case BOILING -> {
				if (zaru.boilTick(GameRules.TICK_MS)) {
					addEvent(EventType.NOODLE_BOILED, null, null, zaru.noodleId(), zaru.no(), null, null, null);
				}
			}
			case READY, SOGGY -> {
				zaru.elapseTick(GameRules.TICK_MS, rules.soggyGraceMs());
				int elapsed = zaru.boiledElapsedMs();
				// 猶予を過ぎてから1秒ごとに減点する（猶予15秒なら 16000、17000、…）。合計は上限まで。
				boolean penaltyTime = elapsed > rules.soggyGraceMs()
						&& (elapsed - rules.soggyGraceMs()) % SOGGY_PENALTY_INTERVAL_MS == 0;
				if (penaltyTime && zaru.soggyPenaltyTotal() < rules.soggyPenaltyMax()) {
					int points = Math.min(rules.soggyPenaltyPerSecond(),
							rules.soggyPenaltyMax() - zaru.soggyPenaltyTotal());
					zaru.addSoggyPenalty(points);
					addEvent(EventType.NOODLE_SOGGY_PENALTY, -points, null, zaru.noodleId(), zaru.no(), null, null,
							null);
				}
				// 減点してから捨てる
				if (elapsed >= rules.autoDiscardMs()) {
					discard(zaru, DiscardReason.AUTO);
				}
			}
		}
	}

	private void discard(Zaru zaru, DiscardReason reason) {
		String noodleId = zaru.noodleId();
		zaru.empty();
		addEvent(EventType.NOODLE_DISCARDED, null, null, noodleId, zaru.no(), null, null, reason);
	}

	/**
	 * ゆで始める（詳細設計 4.2 の「ゆで始める」）。客がいなくてもゆでられる。
	 *
	 * @throws RuleViolation 営業中でない、またはざるが空いていない（ZARU_IN_USE）
	 */
	public void boil(int zaruNo) {
		Zaru zaru = zaru(zaruNo);
		requireRunning();
		if (zaru.state() != ZaruState.EMPTY) {
			throw new RuleViolation(RuleViolation.Code.ZARU_IN_USE);
		}
		zaru.startBoiling("n" + (++lastNoodleNo), rules.boilMs());
	}

	/**
	 * ざるの麺を捨てる（詳細設計 4.2 の「ざるの麺を捨てる」）。ゆで中・ゆで上がり・伸び中のどれでも捨てられ、減点しない。
	 * 空のざるなら何もしない（詳細設計 5.4）。
	 *
	 * @throws RuleViolation 営業中でない
	 */
	public void discardNoodle(int zaruNo) {
		Zaru zaru = zaru(zaruNo);
		requireRunning();
		if (zaru.state() == ZaruState.EMPTY) {
			return;
		}
		discard(zaru, DiscardReason.MANUAL);
	}

	// ---- 丼 ----

	/**
	 * 麺を丼に入れて、客にひも付ける（詳細設計 4.2 の「麺を丼に入れる」）。
	 * ゆで上がりと伸び中のどちらの麺も入れられ、入れた時点で伸びの減点は止まる。
	 * customerId が null なら、客を選ばずに入れて客なし（UNASSIGNED）の丼にする（NIN-64）。
	 *
	 * @throws RuleViolation 営業中でない。ルールは ZARU_EMPTY → NOT_BOILED → BOWL_IN_USE →
	 *                       CUSTOMER_NOT_SEATED → ALREADY_HAS_BOWL の順に調べる（5.2）。客を調べるのは
	 *                       customerId があるときだけ
	 */
	public void plate(int zaruNo, int bowlNo, String customerId) {
		Zaru zaru = zaru(zaruNo);
		Bowl bowl = bowl(bowlNo);
		requireRunning();
		if (zaru.state() == ZaruState.EMPTY) {
			throw new RuleViolation(RuleViolation.Code.ZARU_EMPTY);
		}
		if (zaru.state() == ZaruState.BOILING) {
			throw new RuleViolation(RuleViolation.Code.NOT_BOILED);
		}
		if (bowl.state() != BowlState.EMPTY) {
			throw new RuleViolation(RuleViolation.Code.BOWL_IN_USE);
		}
		if (customerId != null) {
			requireFreeCustomer(customerId);
		}
		bowl.plate(zaru.noodleId(), customerId);
		zaru.empty();
	}

	/**
	 * 客なしの丼を、席の客にひも付ける（詳細設計 4.2 の「丼を客にひも付ける」、NIN-64）。
	 *
	 * @throws RuleViolation 営業中でない。ルールは NO_NOODLES → BOWL_ASSIGNED → CUSTOMER_NOT_SEATED →
	 *                       ALREADY_HAS_BOWL の順に調べる（5.2）
	 */
	public void assignBowl(int bowlNo, String customerId) {
		Bowl bowl = bowl(bowlNo);
		requireRunning();
		if (bowl.state() == BowlState.EMPTY) {
			throw new RuleViolation(RuleViolation.Code.NO_NOODLES);
		}
		if (bowl.state() != BowlState.UNASSIGNED) {
			throw new RuleViolation(RuleViolation.Code.BOWL_ASSIGNED);
		}
		requireFreeCustomer(customerId);
		bowl.assign(customerId);
	}

	/** 席にいて、まだ丼を持っていない客か調べる（CUSTOMER_NOT_SEATED → ALREADY_HAS_BOWL）。 */
	private void requireFreeCustomer(String customerId) {
		requireSeated(customerId);
		if (bowlOf(customerId) != null) {
			throw new RuleViolation(RuleViolation.Code.ALREADY_HAS_BOWL);
		}
	}

	/**
	 * 具材を入れる・直す・外す（詳細設計 4.2）。同じ具材を別の量で入れ直すと上書きし、NASHI で取り除く。
	 * 入っていない具材に NASHI を送っても何もしない（5.4）。
	 *
	 * @throws IllegalArgumentException 具材に合わない量
	 * @throws RuleViolation            営業中でない、麺が入っていない丼（NO_NOODLES）、客なしの丼（NO_CUSTOMER）。
	 *                                  どちらも NASHI でも断る
	 */
	public void putIngredient(int bowlNo, Ingredient ingredient, Amount amount) {
		Bowl bowl = bowl(bowlNo);
		if (amount != Amount.NASHI && !ingredient.accepts(amount)) {
			throw new IllegalArgumentException(ingredient + " に " + amount + " は入れられません");
		}
		requireRunning();
		if (bowl.state() == BowlState.EMPTY) {
			throw new RuleViolation(RuleViolation.Code.NO_NOODLES);
		}
		if (bowl.state() == BowlState.UNASSIGNED) {
			throw new RuleViolation(RuleViolation.Code.NO_CUSTOMER);
		}
		bowl.put(ingredient, amount);
	}

	/**
	 * 丼を客に出す（詳細設計 4.2 の「提供する」、3.5 の「提供したとき」）。
	 * 受け取った客の注文と丼の中身が同じなら SERVE_CORRECT（基本点、提供杯数+1）、違えば SERVE_WRONG（減点）。
	 * どちらでも客はすぐ帰り、丼は空の丼に替わる。丼にひも付いていた別の客は席に残り、
	 * 受け取った客が持っていた別の丼は「退店」になる。
	 *
	 * @throws RuleViolation 営業中でない。ルールは NO_NOODLES → NO_CUSTOMER → CUSTOMER_NOT_SEATED の順に調べる（5.2）
	 */
	public void serve(int bowlNo, String customerId) {
		Bowl bowl = bowl(bowlNo);
		requireRunning();
		if (bowl.state() == BowlState.EMPTY) {
			throw new RuleViolation(RuleViolation.Code.NO_NOODLES);
		}
		if (bowl.state() == BowlState.UNASSIGNED) {
			throw new RuleViolation(RuleViolation.Code.NO_CUSTOMER);
		}
		int seatNo = requireSeated(customerId);
		Customer customer = seats[seatNo - 1];
		String noodleId = bowl.noodleId();
		if (customer.order().items().equals(bowl.ingredients())) {
			servedCount++;
			addEvent(EventType.SERVE_CORRECT, rules.baseScore(), customerId, noodleId, null, bowlNo,
					seatNo, null);
		} else {
			addEvent(EventType.SERVE_WRONG, -rules.wrongServePenalty(), customerId, noodleId, null, bowlNo,
					seatNo, null);
		}
		bowl.reset();
		seats[seatNo - 1] = null;
		Bowl otherBowl = bowlOf(customerId);
		if (otherBowl != null) {
			otherBowl.abandon();
		}
	}

	/**
	 * 丼を捨てる（詳細設計 4.2 の「丼を捨てる」）。ひも付いた客は席に残り、もう一度麺を入れられる。減点しない。
	 * 空の丼なら何もしない（5.4）。
	 *
	 * @throws RuleViolation 営業中でない
	 */
	public void discardBowl(int bowlNo) {
		Bowl bowl = bowl(bowlNo);
		requireRunning();
		bowl.reset();
	}

	/** 客にひも付いた丼。なければ null。 */
	private Bowl bowlOf(String customerId) {
		for (Bowl bowl : bowls) {
			if (bowl.state() == BowlState.ASSIGNED && bowl.customerId().equals(customerId)) {
				return bowl;
			}
		}
		return null;
	}

	/** 席にいる客の席の番号（1〜6）。 */
	private int requireSeated(String customerId) {
		for (int i = 0; i < SEAT_COUNT; i++) {
			if (seats[i] != null && seats[i].id().equals(customerId)) {
				return i + 1;
			}
		}
		throw new RuleViolation(RuleViolation.Code.CUSTOMER_NOT_SEATED);
	}

	// ---- 提供期限 ----

	/**
	 * 席1→6の順に客の期限を減らす。期限を過ぎたら OVERDUE、決まった時間を過ぎたら帰って1アウト（詳細設計 6.2）。
	 * この刻みで座る客は、このあとの手順3で座るので、ここでは減らない。
	 */
	private void countDownDeadlines() {
		for (int i = 0; i < SEAT_COUNT; i++) {
			Customer customer = seats[i];
			if (customer == null) {
				continue;
			}
			customer.countDown(GameRules.TICK_MS);
			if (customer.deadlineRemainingMs() <= -rules.leaveAfterOverdueMs()) {
				leaveByDeadline(i + 1, customer);
				if (phase == Phase.GAME_OVER) {
					return;
				}
			}
		}
	}

	/** 期限切れで客が帰る。丼を持っていたら、丼は「退店」になる（詳細設計 3.5）。 */
	private void leaveByDeadline(int seatNo, Customer customer) {
		seats[seatNo - 1] = null;
		outs++;
		Bowl bowl = bowlOf(customer.id());
		if (bowl != null) {
			bowl.abandon();
		}
		addEvent(EventType.DEADLINE_OUT, null, customer.id(), null, null, bowl == null ? null : bowl.no(), seatNo,
				null);
		if (outs >= MAX_OUTS) {
			phase = Phase.GAME_OVER;
			addEvent(EventType.GAME_OVER, null, null, null, null, null, null, null);
		}
	}

	// ---- 来店 ----

	/** 客が来る。空席があれば座らせ、なければ入店しない。どちらでも次の来店の時刻を決める（詳細設計 7章）。 */
	private void customerArrives() {
		List<Integer> emptySeatNos = emptySeatNos();
		if (emptySeatNos.isEmpty()) {
			addEvent(EventType.CUSTOMER_TURNED_AWAY, null, null, null, null, null, null, null);
		} else {
			int seatNo = customerSource.chooseSeat(emptySeatNos);
			if (!emptySeatNos.contains(seatNo)) {
				throw new IllegalStateException("空いていない席が選ばれました: " + seatNo);
			}
			String id = "c" + (++lastCustomerNo);
			Order order = customerSource.nextOrder();
			seats[seatNo - 1] = new Customer(id, order, Difficulty.deadlineMs(rules, gameTimeMs));
			addEvent(EventType.CUSTOMER_ARRIVED, null, id, null, null, null, seatNo, null);
		}
		scheduleNextArrival();
	}

	private void scheduleNextArrival() {
		int intervalMs = Difficulty.floorToTick(customerSource.nextArrivalIntervalMs(gameTimeMs));
		if (intervalMs < GameRules.TICK_MS) {
			throw new IllegalStateException("来店の間隔が短すぎます: " + intervalMs);
		}
		nextArrivalAtMs = gameTimeMs + intervalMs;
	}

	private List<Integer> emptySeatNos() {
		List<Integer> nos = new ArrayList<>();
		for (int i = 0; i < SEAT_COUNT; i++) {
			if (seats[i] == null) {
				nos.add(i + 1);
			}
		}
		return nos;
	}

	// ---- 一時停止と再開 ----

	/**
	 * 一時停止する。すでに一時停止中なら、理由は最初のまま何もしない（基本設計 8.5）。
	 * 繰り越していた端数は捨てる。
	 */
	public void pause(PauseReason reason) {
		requireNotOver();
		if (phase == Phase.PAUSED) {
			return;
		}
		phase = Phase.PAUSED;
		pauseReason = reason;
		carryMs = 0;
	}

	/** 再開する。カウントダウンを3秒からやり直す。一時停止中でなければ何もしない（基本設計 8.5）。 */
	public void resume() {
		requireNotOver();
		if (phase != Phase.PAUSED) {
			return;
		}
		phase = Phase.COUNTDOWN;
		pauseReason = null;
		countdownRemainingMs = COUNTDOWN_MS;
	}

	private void requireNotOver() {
		if (phase == Phase.GAME_OVER) {
			throw new RuleViolation(RuleViolation.Code.GAME_OVER);
		}
	}

	/** ゲームの操作は営業中だけ受け付ける（基本設計 8.5）。 */
	private void requireRunning() {
		requireNotOver();
		if (phase != Phase.RUNNING) {
			throw new RuleViolation(RuleViolation.Code.NOT_RUNNING);
		}
	}

	// ---- 出来事 ----

	private void addEvent(EventType type, Integer points, String customerId, String noodleId,
			Integer zaru, Integer bowl, Integer seat, DiscardReason reason) {
		events.add(new GameEvent(events.size() + 1, gameTimeMs, type, points,
				customerId, noodleId, zaru, bowl, seat, reason));
		if (points != null) {
			score += points;
		}
	}

	/** 番号が since より大きい出来事（詳細設計 3.6）。 */
	public List<GameEvent> eventsSince(long since) {
		if (since >= events.size()) {
			return List.of();
		}
		int from = (int) Math.max(since, 0);
		return Collections.unmodifiableList(new ArrayList<>(events.subList(from, events.size())));
	}

	/** 今までで最後の出来事の番号。まだなければ0。 */
	public long lastEventSeq() {
		return events.size();
	}

	// ---- 状態を見る ----

	public GameRules rules() {
		return rules;
	}

	public Phase phase() {
		return phase;
	}

	/** 一時停止中だけ値がある。それ以外は null。 */
	public PauseReason pauseReason() {
		return pauseReason;
	}

	/** カウントダウンの残り。カウントダウン中でないときの値に意味はない。 */
	public int countdownRemainingMs() {
		return countdownRemainingMs;
	}

	public long gameTimeMs() {
		return gameTimeMs;
	}

	public int score() {
		return score;
	}

	public int servedCount() {
		return servedCount;
	}

	public int outs() {
		return outs;
	}

	/**
	 * 営業が終わったときの結果。終わる前は null。
	 * 出来事から数えるので、内訳の合計は必ずスコアと合う（受け入れ条件 12）。
	 */
	public GameResult result() {
		if (phase != Phase.GAME_OVER) {
			return null;
		}
		int baseTotal = 0;
		int soggyPoints = 0;
		Set<String> soggyNoodles = new HashSet<>();
		int wrongCount = 0;
		int wrongPoints = 0;
		int deadlineOuts = 0;
		for (GameEvent event : events) {
			switch (event.type()) {
				case SERVE_CORRECT -> baseTotal += event.points();
				case NOODLE_SOGGY_PENALTY -> {
					soggyPoints += event.points();
					soggyNoodles.add(event.noodleId());
				}
				case SERVE_WRONG -> {
					wrongCount++;
					wrongPoints += event.points();
				}
				case DEADLINE_OUT -> deadlineOuts++;
				default -> {
					// 点数に関わらない出来事
				}
			}
		}
		return new GameResult(baseTotal,
				new GameResult.Penalty(soggyNoodles.size(), soggyPoints),
				new GameResult.Penalty(wrongCount, wrongPoints),
				deadlineOuts);
	}

	/** 席1〜6。 */
	public List<Seat> seats() {
		List<Seat> list = new ArrayList<>(SEAT_COUNT);
		for (int i = 0; i < SEAT_COUNT; i++) {
			list.add(new Seat(i + 1, seats[i]));
		}
		return List.copyOf(list);
	}

	/** 番号 no（1〜6）の席。 */
	public Seat seat(int no) {
		if (no < 1 || no > SEAT_COUNT) {
			throw new IllegalArgumentException("席の番号は1〜" + SEAT_COUNT + "です: " + no);
		}
		return new Seat(no, seats[no - 1]);
	}

	/** ざる1〜4。 */
	public List<Zaru> zarus() {
		return List.copyOf(zarus);
	}

	/** 番号 no（1〜4）のざる。番号の範囲は API の入り口で確かめる（400）ので、ここでは IllegalArgumentException にする。 */
	public Zaru zaru(int no) {
		if (no < 1 || no > ZARU_COUNT) {
			throw new IllegalArgumentException("ざるの番号は1〜" + ZARU_COUNT + "です: " + no);
		}
		return zarus.get(no - 1);
	}

	/** 作業台の丼。 */
	public List<Bowl> bowls() {
		return List.copyOf(bowls);
	}

	/** 番号 no（1〜作業台の枠の数）の丼。番号の範囲は API の入り口で確かめる（400）。 */
	public Bowl bowl(int no) {
		if (no < 1 || no > bowls.size()) {
			throw new IllegalArgumentException("丼の番号は1〜" + bowls.size() + "です: " + no);
		}
		return bowls.get(no - 1);
	}
}
