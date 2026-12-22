package io.github.parusu37890.ninniku.domain;

/**
 * 鍋のざる（詳細設計 3.4）。1つで麺1杯分をゆでる。状態は Game が書き換える。
 */
public final class Zaru {

	private final int no;
	private ZaruState state = ZaruState.EMPTY;
	private String noodleId;
	/** ゆで上がりまでの残り。ゆで中だけ意味がある。 */
	private int boilRemainingMs;
	/** ゆで上がってからの時間。ゆで上がりと伸び中だけ意味がある。 */
	private int boiledElapsedMs;
	/** この麺の伸びの減点の合計（正の数）。 */
	private int soggyPenaltyTotal;

	Zaru(int no) {
		this.no = no;
	}

	void startBoiling(String noodleId, int boilMs) {
		this.state = ZaruState.BOILING;
		this.noodleId = noodleId;
		this.boilRemainingMs = boilMs;
		this.boiledElapsedMs = 0;
		this.soggyPenaltyTotal = 0;
	}

	/** ゆで中の時間を1刻み進める。ゆで上がったら true。 */
	boolean boilTick(int ms) {
		boilRemainingMs -= ms;
		if (boilRemainingMs > 0) {
			return false;
		}
		state = ZaruState.READY;
		boilRemainingMs = 0;
		boiledElapsedMs = 0;
		return true;
	}

	/** ゆで上がってからの時間を1刻み進める。猶予を過ぎたら伸び中にする。 */
	void elapseTick(int ms, int soggyGraceMs) {
		boiledElapsedMs += ms;
		if (boiledElapsedMs > soggyGraceMs) {
			state = ZaruState.SOGGY;
		}
	}

	void addSoggyPenalty(int points) {
		soggyPenaltyTotal += points;
	}

	/** 麺をなくして空にする（捨てた、または丼に入れた）。 */
	void empty() {
		state = ZaruState.EMPTY;
		noodleId = null;
		boilRemainingMs = 0;
		boiledElapsedMs = 0;
		soggyPenaltyTotal = 0;
	}

	public int no() {
		return no;
	}

	public ZaruState state() {
		return state;
	}

	/** 空なら null。 */
	public String noodleId() {
		return noodleId;
	}

	public int boilRemainingMs() {
		return boilRemainingMs;
	}

	public int boiledElapsedMs() {
		return boiledElapsedMs;
	}

	int soggyPenaltyTotal() {
		return soggyPenaltyTotal;
	}
}
