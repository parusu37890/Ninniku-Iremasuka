package io.github.parusu37890.ninniku.system;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import java.util.Map;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Mouse;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.BoundingBox;
import com.microsoft.playwright.options.RequestOptions;

/** システムテストで画面を操作する道具。遊ぶ人と同じように、押す・スワイプするで動かす。 */
final class Screen {

	private final Page page;
	private final String baseUrl;

	Screen(Page page, String baseUrl) {
		this.page = page;
		this.baseUrl = baseUrl;
	}

	Page page() {
		return page;
	}

	/** 手動の時計とシードでタイトルを開く（詳細設計 8.9）。 */
	Screen openTitle(long seed) {
		page.navigate(baseUrl + "/?clock=MANUAL&seed=" + seed);
		return this;
	}

	/** スタートを押し、カウントダウンの途中まで進める。 */
	Screen start() {
		page.getByText("スタート").click();
		waitForState("s => s.phase === 'COUNTDOWN'");
		return this;
	}

	/** 営業を始め、カウントダウンを終える。最初の客 c1 が座っている。 */
	Screen startRunning(long seed) {
		openTitle(seed).start();
		advance(3_000);
		waitForState("s => s.phase === 'RUNNING'");
		return this;
	}

	/** 手動の時計を進め、画面がその状態を受け取るまで待つ。 */
	void advance(long ms) {
		String gameId = (String) page.evaluate("() => window.ninniku.app.gameId");
		String text = page.request().post(baseUrl + "/api/games/" + gameId + "/advance",
				RequestOptions.create().setData(Map.of("ms", ms))).text();
		page.waitForFunction("""
				text => {
				  const expected = JSON.parse(text), app = window.ninniku.app;
				  return app.screen === 'result' || (app.state && app.state.gameTimeMs === expected.gameTimeMs
				    && app.state.phase === expected.phase && app.eventSeq === expected.lastEventSeq
				    && app.state.countdownRemainingMs === expected.countdownRemainingMs);
				}""", text);
	}

	/** 画面が持つサーバーの状態が条件を満たすまで待つ。条件は「s => …」の形の JavaScript。 */
	void waitForState(String condition) {
		page.waitForFunction("source => { const s = window.ninniku.app.state; return !!s && eval(source)(s); }", condition);
	}

	Object state(String expression) {
		return page.evaluate("source => eval(source)(window.ninniku.app.state)", expression);
	}

	Locator zaru(int no) {
		return page.locator(".zaru[data-no='" + no + "']");
	}

	Locator bowl(int no) {
		return page.locator(".bowl-slot[data-no='" + no + "']");
	}

	Locator ticket(String customerId) {
		return page.locator(".ticket[data-customer='" + customerId + "']");
	}

	Locator ingredient(String key, String amount) {
		return page.locator(".ing-btn[data-ingredient='" + key + "'][data-amount='" + amount + "']");
	}

	/** コールの欄の、上から（左から）index 番目の具材（0がヤサイ、6がうずら）。 */
	Locator callCell(int index) {
		return page.locator(".call-cells > *").nth(index);
	}

	Locator notices() {
		return page.locator(".notice");
	}

	void swipe(Locator from, Locator to) {
		BoundingBox end = to.boundingBox();
		swipeTo(from, end.x + end.width / 2, end.y + end.height / 2);
	}

	void swipeTo(Locator from, double x, double y) {
		press(from);
		page.mouse().move(x, y, new Mouse.MoveOptions().setSteps(6));
		page.mouse().up();
	}

	/** 指を置いて、離さずに少し動かす（ドラッグの途中）。 */
	void press(Locator from) {
		BoundingBox box = from.boundingBox();
		page.mouse().move(box.x + box.width / 2, box.y + box.height / 2);
		page.mouse().down();
		page.mouse().move(box.x + box.width / 2 + 12, box.y + box.height / 2 + 12);
	}

	/** ざる1でゆで、取れるまで進める。 */
	void boilReady() {
		zaru(1).click();
		waitForState("s => s.zarus[0].state === 'BOILING'");
		advance(20_000);
		assertThat(zaru(1)).containsText("取れる");
	}

	/** 客 c1 の丼を、丼1に作る（注文票を押してから麺を入れる）。 */
	void plateForFirstCustomer() {
		boilReady();
		ticket("c1").click();
		swipe(zaru(1), bowl(1));
		waitForState("s => s.bowls[0].customerId === 'c1'");
	}

	/** 丼1に、c1 の注文どおりに具材を入れる。 */
	@SuppressWarnings("unchecked")
	void fillAsOrdered() {
		Map<String, String> order = (Map<String, String>) state("s => s.seats.find(x => x.customer && x.customer.id === 'c1').customer.order");
		order.forEach((key, amount) -> {
			swipe(ingredient(key, amount), bowl(1));
			waitForState("s => s.bowls[0].ingredients." + key + " === '" + amount + "'");
		});
	}
}
