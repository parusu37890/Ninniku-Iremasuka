package io.github.parusu37890.ninniku.system;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.options.BoundingBox;

/**
 * 画面のシステムテスト（詳細設計 10.1 の ST、NIN-56）。本物のサーバーとブラウザーで、手動の時計を進めながら動かす。
 * ブラウザーは PC に入っている Edge を使う。ほかのものにするときは -Dst.browser=chrome のように渡す。
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ScreenTest {

	/** 画面の大きさ（詳細設計 8.2）。 */
	enum Device {
		PORTRAIT(390, 844), LANDSCAPE(844, 390), PC(1280, 800);

		final int width;
		final int height;

		Device(int width, int height) {
			this.width = width;
			this.height = height;
		}
	}

	private static final long SEED = 42;

	@LocalServerPort
	private int port;

	private Playwright playwright;
	private Browser browser;
	private BrowserContext context;

	@BeforeAll
	void launch() {
		playwright = Playwright.create(new Playwright.CreateOptions()
				.setEnv(Map.of("PLAYWRIGHT_SKIP_BROWSER_DOWNLOAD", "1")));
		browser = playwright.chromium().launch(new BrowserType.LaunchOptions()
				.setChannel(System.getProperty("st.browser", "msedge")));
	}

	@AfterAll
	void close() {
		playwright.close();
	}

	@AfterEach
	void closeContext() {
		context.close();
	}

	private Screen open(Device device) {
		context = browser.newContext(new Browser.NewContextOptions().setViewportSize(device.width, device.height));
		context.setDefaultTimeout(8_000);
		return new Screen(context.newPage(), "http://localhost:" + port);
	}

	private Screen running(Device device) {
		return open(device).startRunning(SEED);
	}

	private static Pattern cls(String name) {
		return Pattern.compile("(^|\\s)" + name + "(\\s|$)");
	}

	// ---- 縦・横・PC で同じように遊べる（受け入れ条件 19） ----

	@ParameterizedTest(name = "{0}")
	@EnumSource(Device.class)
	@DisplayName("ゆでて盛り付け、注文どおりに出すと +100 の知らせが出てスコアが100になる")
	void serveOneBowl(Device device) {
		Screen screen = running(device);
		screen.plateForFirstCustomer();
		screen.fillAsOrdered();

		screen.swipe(screen.bowl(1), screen.ticket("c1"));

		assertThat(screen.notices().filter(new Locator.FilterOptions().setHasText("+100 提供"))).isVisible();
		assertThat(screen.page().locator(".score-value")).hasText("100");
		assertThat(screen.ticket("c1")).hasCount(0);
	}

	@ParameterizedTest(name = "{0}")
	@EnumSource(Device.class)
	@DisplayName("客を選ばずに麺を入れると「席？」になり、注文票を押すと客が決まる")
	void assignLater(Device device) {
		Screen screen = running(device);
		screen.boilReady();

		screen.swipe(screen.zaru(1), screen.bowl(2));
		assertThat(screen.bowl(2)).containsText("席？");
		assertThat(screen.page().locator(".callbar")).containsText("注文票を押すと、この丼のお客さんが決まって");

		screen.ticket("c1").click();
		assertThat(screen.bowl(2)).containsText("席" + screen.state("s => s.seats.find(x => x.customer).no"));
	}

	/** 客なしの丼を丼2と丼3に作る。あとに入れた丼3が選ばれている。 */
	private Screen withTwoUnassignedBowls() {
		Screen screen = running(Device.PORTRAIT);
		screen.zaru(2).click();
		screen.waitForState("s => s.zarus[1].state === 'BOILING'");
		screen.boilReady();
		screen.swipe(screen.zaru(1), screen.bowl(2));
		assertThat(screen.bowl(2)).containsText("席？");
		screen.swipe(screen.zaru(2), screen.bowl(3));
		assertThat(screen.bowl(3)).containsText("席？");
		return screen;
	}

	@Test
	@DisplayName("客なしの丼が2つあり、どれも選んでいなければ、番号の小さい丼に客が決まる（NIN-65）")
	void assignSmallestUnassignedBowl() {
		Screen screen = withTwoUnassignedBowls();
		screen.bowl(1).click();
		assertThat(screen.bowl(1)).hasClass(cls("selected"));

		screen.ticket("c1").click();

		screen.waitForState("s => s.bowls[1].customerId === 'c1'");
		assertThat(screen.bowl(2)).hasClass(cls("selected"));
		assertThat(screen.bowl(3)).containsText("席？");
		assertThat(screen.page().locator(".call-cells > *")).hasCount(7);
	}

	@Test
	@DisplayName("客なしの丼が2つあっても、選んでいる丼があれば、その丼に客が決まる")
	void assignSelectedUnassignedBowl() {
		Screen screen = withTwoUnassignedBowls();

		screen.ticket("c1").click();

		screen.waitForState("s => s.bowls[2].customerId === 'c1'");
		assertThat(screen.bowl(2)).containsText("席？");
	}

	@ParameterizedTest(name = "{0}")
	@EnumSource(Device.class)
	@DisplayName("営業画面の押す所が全部、画面の中に収まる（スクロールしない）")
	void everythingFits(Device device) {
		Screen screen = running(device);

		for (Locator item : screen.page().locator(
				".seats > * > *, .zaru, .bowl-slot, .ing-btn, .trash, .round-btn, .callbar").all()) {
			BoundingBox box = item.boundingBox();
			assertThat(box.x).as(item.toString()).isGreaterThanOrEqualTo(-0.5);
			assertThat(box.y).as(item.toString()).isGreaterThanOrEqualTo(-0.5);
			assertThat(box.x + box.width).as(item.toString()).isLessThanOrEqualTo(device.width + 0.5);
			assertThat(box.y + box.height).as(item.toString()).isLessThanOrEqualTo(device.height + 0.5);
		}
		assertThat((Boolean) screen.page().evaluate(
				"() => document.documentElement.scrollHeight <= innerHeight && document.documentElement.scrollWidth <= innerWidth"))
				.isTrue();
	}

	@ParameterizedTest(name = "{0}")
	@EnumSource(value = Device.class, names = { "LANDSCAPE", "PC" })
	@DisplayName("横の配置では、知らせが3行並んでも、具材の欄にもスコアの帯にも重ならない（NIN-67）")
	void noticesDoNotCoverIngredients(Device device) {
		Screen screen = running(device);
		screen.boilReady();

		screen.advance(18_000);

		assertThat(screen.notices()).hasCount(3);
		// 知らせは1.5秒で消えるので、位置は1回でまとめて測る
		assertThat((Boolean) screen.page().evaluate("""
				() => {
				  const box = (selector) => document.querySelector(selector).getBoundingClientRect();
				  const notices = [...document.querySelectorAll('.notice')].map((n) => n.getBoundingClientRect());
				  return notices.length === 3 && notices.every((n) =>
				    n.top >= box('.topbar').bottom && n.bottom <= box('.ingredients').top
				    && n.left >= box('.right').left - 0.5 && n.right <= box('.right').right + 0.5);
				}""")).isTrue();
	}

	@Test
	@DisplayName("丼の画像は、どの組み合わせでも欠けずに出て、全部で 2MB より軽く、読み上げの文字も正しい（NIN-48）")
	void bowlImages() {
		Screen screen = open(Device.PORTRAIT);
		screen.page().navigate("http://localhost:" + port + "/");

		@SuppressWarnings("unchecked")
		Map<String, Object> result = (Map<String, Object>) screen.page().evaluate("""
				async () => {
				  const box = document.createElement('div');
				  let html = window.drawBowl({ w: 74, soup: 'false' });
				  const amounts = ['NASHI', 'SUKUNAME', 'FUTSU', 'MASHI', 'MASHIMASHI'];
				  for (const yasai of amounts) {
				    for (const amount of amounts) {
				      for (const flag of ['false', 'true']) {
				        html += window.drawBowl({ w: 74, yasai, karame: flag, ninniku: amount, abura: amount,
				          tamanegi: flag, cheese: flag, uzura: flag });
				      }
				    }
				  }
				  box.innerHTML = html;
				  const urls = [...new Set([...box.querySelectorAll('img')].map((img) => img.src))];
				  const missing = [];
				  let bytes = 0;
				  for (const url of urls) {
				    const res = await fetch(url);
				    const body = await res.blob();
				    bytes += body.size;
				    if (!res.ok || !(await createImageBitmap(body).catch(() => null))) missing.push(url);
				  }
				  const labels = [...new Set([...box.querySelectorAll('[role=img]')].map((e) => e.getAttribute('aria-label')))];
				  return { files: urls.length, missing, bytes, labels };
				}""");

		// 空の丼1 ＋ ラーメン（ヤサイ5段階×カラメ2）＋ ヤサイ5段階ごとに（アブラ4・ニンニク4・チーズ・玉ねぎ・うずら）
		assertThat(result.get("files")).isEqualTo(1 + 10 + 5 * 11);
		assertThat((List<?>) result.get("missing")).isEmpty();
		assertThat(result.get("labels")).isEqualTo(List.of("空の丼", "ラーメンの丼"));
		assertThat(((Number) result.get("bytes")).longValue()).isLessThan(2_000_000);
	}

	@Test
	@DisplayName("向きを変えると配置が替わり、営業は止まらず、ドラッグの途中なら取り消す")
	void rotate() {
		Screen screen = running(Device.PORTRAIT);
		assertThat(screen.page().locator("#stage")).hasClass(cls("layout-portrait"));
		screen.press(screen.ingredient("YASAI", "MASHI"));
		assertThat(screen.page().locator(".drag-ghost")).isVisible();

		screen.page().setViewportSize(Device.LANDSCAPE.width, Device.LANDSCAPE.height);

		assertThat(screen.page().locator("#stage")).hasClass(cls("layout-landscape"));
		assertThat(screen.page().locator(".drag-ghost")).hasCount(0);
		screen.advance(1_000);
		assertThat(screen.state("s => s.phase")).isEqualTo("RUNNING");
	}

	// ---- 注文票とコール（受け入れ条件 6・7） ----

	@ParameterizedTest(name = "{0}")
	@EnumSource(value = Device.class, names = { "PORTRAIT", "LANDSCAPE" })
	@DisplayName("コールは、丼が客に付くまで注文票に出ず、付くと注文票とコールの欄に出る")
	void callAppearsAfterPlating(Device device) {
		Screen screen = running(device);
		Locator ticket = screen.ticket("c1");
		assertThat(ticket).containsText("小");
		assertThat(ticket.locator(".ticket-calls")).hasCount(0);
		assertThat(ticket).not().hasAttribute("aria-label", Pattern.compile("コール"));

		screen.plateForFirstCustomer();

		assertThat(ticket.locator(".tcall").first()).isVisible();
		assertThat(ticket).hasAttribute("aria-label", Pattern.compile("コール ヤサイ"));
		assertThat(screen.page().locator(".call-cells > *")).hasCount(7);
	}

	@ParameterizedTest(name = "{0}")
	@EnumSource(value = Device.class, names = { "PORTRAIT", "LANDSCAPE" })
	@DisplayName("コールの欄は、まだなら色なし、量が違えば赤、入れ直して合えば緑になる")
	void callColors(Device device) {
		Screen screen = running(device);
		screen.plateForFirstCustomer();
		String ordered = (String) screen.state("s => s.seats.find(x => x.customer && x.customer.id === 'c1').customer.order.YASAI");
		String wrong = ordered.equals("MASHI") ? "FUTSU" : "MASHI";
		assertThat(screen.callCell(0)).not().hasClass(Pattern.compile("(^|\\s)(ok|ng)(\\s|$)"));

		screen.swipe(screen.ingredient("YASAI", wrong), screen.bowl(1));
		assertThat(screen.callCell(0)).hasClass(cls("ng"));

		screen.swipe(screen.ingredient("YASAI", ordered), screen.bowl(1));
		assertThat(screen.callCell(0)).hasClass(cls("ok"));
	}

	@Test
	@DisplayName("頼まれていない具材を入れると赤い枠になり、押すと外れる")
	void removeUnordered() {
		Screen screen = running(Device.PORTRAIT);
		screen.plateForFirstCustomer();
		List<String> onOff = List.of("KARAME", "TAMANEGI", "CHEESE", "UZURA");
		String extra = (String) screen.page().evaluate(
				"keys => { const o = window.ninniku.app.state.seats.find(x => x.customer && x.customer.id === 'c1').customer.order;"
						+ " return keys.find(k => !o[k]) || null; }", onOff);
		assertThat(extra).as("シード42の c1 に、頼んでいないものがある").isNotNull();

		screen.swipe(screen.ingredient(extra, "ARI"), screen.bowl(1));
		Locator cell = screen.callCell(3 + onOff.indexOf(extra));
		assertThat(cell).hasClass(cls("ng"));

		cell.click();
		assertThat(cell).not().hasClass(cls("ng"));
		assertThat(screen.state("s => Object.keys(s.bowls[0].ingredients).length")).isEqualTo(0);
	}

	// ---- 断られたとき・何もない所で離したとき（8.6、受け入れ条件 17） ----

	@Test
	@DisplayName("ゆで中の麺を丼へスワイプすると「ゆで時間が足りません」と出て、1.5秒で消える")
	void notBoiled() {
		Screen screen = running(Device.PORTRAIT);
		screen.zaru(1).click();
		assertThat(screen.zaru(1)).containsText("あと20秒");

		screen.swipe(screen.zaru(1), screen.bowl(1));

		assertThat(screen.notices()).hasText("ゆで時間が足りません");
		assertThat(screen.zaru(1)).containsText("あと20秒");
		assertThat(screen.bowl(1)).containsText("空の丼");
		assertThat(screen.notices()).hasCount(0);
	}

	@ParameterizedTest(name = "{0}")
	@EnumSource(value = Device.class, names = { "PORTRAIT", "LANDSCAPE" })
	@DisplayName("具材のボタンを押しただけなら、丼へスワイプすることを知らせる。続けて押しても1行だけ（NIN-66）")
	void ingredientTapHint(Device device) {
		Screen screen = running(device);

		screen.ingredient("YASAI", "MASHI").click();
		screen.ingredient("CHEESE", "ARI").click();

		assertThat(screen.notices()).hasText("具材は丼へスワイプして入れます");
		assertThat(screen.notices()).hasCount(0);
	}

	@Test
	@DisplayName("具材を丼へスワイプして入れたときは、知らせを出さない")
	void noHintAfterSwipe() {
		Screen screen = running(Device.PORTRAIT);
		screen.plateForFirstCustomer();

		screen.swipe(screen.ingredient("YASAI", "MASHI"), screen.bowl(1));

		screen.waitForState("s => s.bowls[0].ingredients.YASAI === 'MASHI'");
		assertThat(screen.notices()).hasCount(0);
	}

	@Test
	@DisplayName("何もない所で離したら、何も起きない")
	void dropNowhere() {
		Screen screen = running(Device.PORTRAIT);
		screen.boilReady();

		screen.swipeTo(screen.zaru(1), 195, 838);

		assertThat(screen.page().locator(".drag-ghost")).hasCount(0);
		assertThat(screen.zaru(1)).containsText("取れる");
		assertThat(screen.notices()).hasCount(0);
	}

	@Test
	@DisplayName("ゴミ箱へスワイプすると、丼もざるの麺も捨てられる（受け入れ条件 5・21）")
	void discard() {
		Screen screen = running(Device.PORTRAIT);
		screen.plateForFirstCustomer();
		screen.swipe(screen.bowl(1), screen.page().locator("[data-drop='bench-trash']"));
		assertThat(screen.bowl(1)).containsText("空の丼");

		screen.zaru(2).click();
		assertThat(screen.zaru(2)).containsText("あと20秒");
		screen.swipe(screen.zaru(2), screen.page().locator("[data-drop='pot-trash']"));
		assertThat(screen.zaru(2)).containsText("押してゆでる");
		assertThat(screen.page().locator(".score-value")).hasText("0");
	}

	// ---- 時間とともに変わる表示（受け入れ条件 2・4・5・9） ----

	@Test
	@DisplayName("ざるの札は、ゆで中・取れる・伸び中と変わり、伸びの減点を知らせる")
	void zaruTags() {
		Screen screen = running(Device.PORTRAIT);
		screen.boilReady();

		screen.advance(15_100);
		assertThat(screen.zaru(1)).containsText("伸び中");

		screen.advance(900);
		assertThat(screen.notices()).hasText("−5 麺の伸び（ざる1）");
		assertThat(screen.page().locator(".score-value")).hasText("−5");
	}

	@Test
	@DisplayName("期限を過ぎた注文票は赤い「超過」になり、客が帰るとアウトの印が付く")
	void overdue() {
		Screen screen = running(Device.PORTRAIT);

		screen.advance(94_900);
		assertThat(screen.ticket("c1").locator(".time")).hasText("超過 4秒");
		assertThat(screen.ticket("c1").locator(".time")).hasClass(cls("over"));

		screen.advance(10_100);
		assertThat(screen.ticket("c1")).hasCount(0);
		assertThat(screen.page().locator(".out-dot.on")).hasCount(1);
		assertThat(screen.notices()).containsText("お客さんが帰った");
	}

	@Test
	@DisplayName("客が帰った丼は「退店」になり、別の客に出せる")
	void abandonedBowl() {
		Screen screen = running(Device.PORTRAIT);
		screen.plateForFirstCustomer();
		screen.advance(85_000);
		assertThat(screen.bowl(1)).containsText("退店");
		screen.bowl(1).click();
		assertThat(screen.page().locator(".callbar")).hasClass(cls("abandoned"));

		String other = (String) screen.state("s => s.seats.find(x => x.customer).customer.id");
		screen.swipe(screen.bowl(1), screen.ticket(other));

		assertThat(screen.bowl(1)).containsText("空の丼");
		assertThat(screen.ticket(other)).hasCount(0);
	}

	// ---- 止まる・再開する（受け入れ条件 14・18） ----

	@Test
	@DisplayName("画面が隠れたら止まり、戻っても再開ボタンを押すまで止まったまま")
	void pausesWhenHidden() {
		Screen screen = running(Device.PORTRAIT);

		setVisibility(screen, "hidden");
		screen.waitForState("s => s.pauseReason === 'HIDDEN'");
		setVisibility(screen, "visible");
		screen.advance(5_000);
		assertThat(screen.page().locator(".overlay-title")).hasText("一時停止中");
		assertThat(screen.state("s => s.gameTimeMs")).isEqualTo(0);

		screen.page().locator("[data-tap='resume']").click();
		assertThat(screen.page().locator(".countdown-num")).hasText("3");
	}

	private static void setVisibility(Screen screen, String value) {
		screen.page().evaluate("value => { Object.defineProperty(document, 'visibilityState', { value, configurable: true });"
				+ " document.dispatchEvent(new Event('visibilitychange')); }", value);
	}

	@Test
	@DisplayName("カウントダウン中も止められ、再開すると3からやり直す")
	void pauseDuringCountdown() {
		Screen screen = open(Device.PORTRAIT).openTitle(SEED).start();
		screen.advance(1_500);
		assertThat(screen.page().locator(".countdown-num")).hasText("2");

		screen.page().locator(".overlay [data-tap='pause']").click();
		assertThat(screen.page().locator(".overlay-title")).hasText("一時停止中");
		screen.page().locator("[data-tap='resume']").click();

		assertThat(screen.page().locator(".countdown-num")).hasText("3");
	}

	@Test
	@DisplayName("通信が切れたら知らせ、つながったら元に戻る")
	void connectionLost() {
		Screen screen = running(Device.PORTRAIT);

		context.setOffline(true);
		assertThat(screen.page().locator(".overlay-title")).hasText("通信が切れました");

		context.setOffline(false);
		assertThat(screen.page().locator(".overlay")).hasCount(0);
	}

	// ---- 結果とハイスコア（受け入れ条件 12・13） ----

	@Test
	@DisplayName("3アウトで結果の画面になり、内訳が出る。ハイスコアは読み込み直しても残り、下回っても変わらない")
	void resultAndHighScore() {
		Screen screen = running(Device.PORTRAIT);
		screen.plateForFirstCustomer();
		screen.fillAsOrdered();
		screen.swipe(screen.bowl(1), screen.ticket("c1"));
		screen.waitForState("s => s.score === 100");
		screen.advance(600_000);
		Page page = screen.page();
		assertThat(page.locator(".result-score b")).hasText("100");
		assertThat(page.locator(".result-new")).isVisible();
		assertThat(page.locator(".result-table .pts")).hasText(new String[] { "+100", "0", "0" });
		assertThat(page.locator(".result-table .out")).containsText("3回");

		page.reload();
		assertThat(page.locator(".title-high b")).hasText("100");

		screen.startRunning(SEED);
		screen.advance(600_000);
		assertThat(page.locator(".result-score b")).hasText("0");
		assertThat(page.locator(".result-new")).hasCount(0);
		assertThat(page.locator(".result-sub")).containsText("ハイスコア 100");
	}
}
