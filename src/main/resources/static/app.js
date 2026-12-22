'use strict';
/*
 * 『ニンニク入れますか？』の画面（詳細設計 8章）。フレームワークとビルドは使わない（8.9）。
 * サーバーから受け取った状態と、画面だけが持つ状態（選んでいる注文票、ドラッグ中のものなど）から
 * 画面を描き直す（基本設計 2.2）。描き直しは場所（region）ごとに、中身が変わったところだけ差し替える。
 */
(function () {

  // ---- 画面だけが使う値（詳細設計 11章。NIN-36 で yml に入れないと決めた） ----
  /** 状態を問い合わせる間隔。 */
  const POLL_INTERVAL_MS = 200;
  /** 得点の知らせを出す時間。 */
  const NOTICE_MS = 1500;
  /** 得点の知らせを並べる最大の行数。 */
  const NOTICE_MAX = 3;
  /** 3アウトで終わってから結果の画面に替わるまで。3アウト目の知らせを読めるように、知らせと同じ長さにする。 */
  const GAME_OVER_DELAY_MS = 1500;
  /** ハイスコアを保存するブラウザーの localStorage のキー（基本設計 8.3）。 */
  const HIGH_SCORE_KEY = 'ninniku.highScore';
  /** 残り時間を補うのは、最後に状態を受け取ってからこの時間まで。通信が止まっても数字が走り続けないようにする。 */
  const MAX_INTERPOLATION_MS = 1000;
  /** 残り時間を滑らかに見せるための描き直しの間隔。 */
  const REDRAW_INTERVAL_MS = 100;
  /** 指がこれだけ動いたらドラッグとみなす。これより小さければ「押した」とみなす。 */
  const DRAG_THRESHOLD_PX = 6;
  /** 縦用と横用の配置の論理サイズ（8.2）。 */
  const LAYOUTS = { portrait: { w: 390, h: 844 }, landscape: { w: 844, h: 390 } };

  /** 具材。並び順はコールの欄と同じ（ヤサイ・ニンニク・アブラ・カラメ・玉ねぎ・チーズ・うずら）。 */
  const INGREDIENTS = [
    { key: 'YASAI', name: 'ヤサイ', icon: 'i-yasai', call: true, color: '#CFE3A4' },
    { key: 'NINNIKU', name: 'ニンニク', icon: 'i-ninniku', call: true, color: '#F5EED3' },
    { key: 'ABURA', name: 'アブラ', icon: 'i-abura', call: true, color: '#F3D08F' },
    { key: 'KARAME', name: 'カラメ', icon: 'i-karame', call: false, cls: 'karame' },
    { key: 'TAMANEGI', name: '玉ねぎ', icon: 'i-tamanegi', call: false, cls: 'tamanegi', topping: true },
    { key: 'CHEESE', name: 'チーズ', icon: 'i-cheese', call: false, cls: 'cheese', topping: true },
    { key: 'UZURA', name: 'うずら', icon: 'i-uzura', call: false, cls: 'uzura', topping: true },
  ];
  const CALL_AMOUNTS = ['SUKUNAME', 'FUTSU', 'MASHI', 'MASHIMASHI'];
  const AMOUNT_NAMES = { SUKUNAME: '少なめ', FUTSU: '普通', MASHI: 'マシ', MASHIMASHI: 'マシマシ', ARI: 'あり', NASHI: 'なし' };

  const stage = document.getElementById('stage');
  const viewportEl = document.getElementById('viewport');
  const devPanel = document.getElementById('dev-panel');

  /** 画面の状態。サーバーの状態は state にそのまま持つ。 */
  const app = {
    screen: 'title',
    /** 結果の画面に出すもの。onGameOver で作る。 */
    result: null,
    layout: null,
    scale: 1,
    gameId: null,
    /** 最後に受け取った状態と、受け取った時刻（performance.now()）。 */
    state: null,
    stateAt: 0,
    /** 受け取り済みの出来事の番号。出来事は「状態を取る」でだけ受け取る（基本設計 4章）。 */
    eventSeq: 0,
    connectionLost: false,
    selectedCustomerId: null,
    selectedBowlNo: null,
    notices: [],
    /** 指を置いた所。動かせばドラッグ（drag）になる。 */
    press: null,
    drag: null,
    dev: readDevParams(),
  };

  // ---- 開発用の入口（8.9） ----

  /** URL の ?clock=MANUAL&seed=42 を読む。どちらも省略できる。 */
  function readDevParams() {
    const params = new URLSearchParams(location.search);
    const clock = params.get('clock');
    const seedText = params.get('seed');
    const seed = seedText !== null && /^\d+$/.test(seedText) ? Number(seedText) : null;
    return {
      clock: clock === 'MANUAL' || clock === 'REAL' ? clock : null,
      seed: seed !== null && Number.isSafeInteger(seed) ? seed : null,
    };
  }

  // ---- 小さな道具 ----

  function escapeHtml(text) {
    return String(text).replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
  }

  function icon(id, size) {
    return '<svg width="' + size + '" height="' + size + '" aria-hidden="true"><use href="#' + id + '"></use></svg>';
  }

  function sleep(ms) {
    return new Promise((resolve) => setTimeout(resolve, ms));
  }

  /** 残り時間の秒数は切り上げる（6.2）。 */
  function ceilSeconds(ms) {
    return Math.max(0, Math.ceil(ms / 1000));
  }

  /** 超過した時間の秒数は切り捨てる（6.2）。 */
  function floorSeconds(ms) {
    return Math.max(0, Math.floor(ms / 1000));
  }

  function formatScore(score) {
    return score < 0 ? '−' + Math.abs(score).toLocaleString('ja-JP') : score.toLocaleString('ja-JP');
  }

  function ingredientOf(key) {
    return INGREDIENTS.find((ingredient) => ingredient.key === key);
  }

  // ---- サーバーとのやり取り ----

  /**
   * API を呼ぶ。返事は { ok, status, data }。通信できなかったときは status が 0。
   * keepalive は、画面が隠れたときの一時停止（基本設計 3.4）で使う。
   */
  async function api(method, path, body, keepalive) {
    const options = { method, headers: { Accept: 'application/json, application/problem+json' }, keepalive: !!keepalive };
    if (body !== undefined) {
      options.headers['Content-Type'] = 'application/json';
      options.body = JSON.stringify(body);
    }
    try {
      const response = await fetch(path, options);
      const text = await response.text();
      return { ok: response.ok, status: response.status, data: text ? JSON.parse(text) : null };
    } catch (error) {
      return { ok: false, status: 0, data: null };
    }
  }

  function gamePath(suffix) {
    return '/api/games/' + encodeURIComponent(app.gameId) + (suffix || '');
  }

  /** 営業を始める。URL に ?clock= や ?seed= があれば、それで始める。 */
  async function startGame() {
    const body = {};
    if (app.dev.clock) body.clock = app.dev.clock;
    if (app.dev.seed !== null) body.seed = app.dev.seed;
    const res = await api('POST', '/api/games', body);
    if (!res.ok) {
      notify('営業を始められませんでした', 'info');
      render();
      return;
    }
    app.gameId = res.data.gameId;
    app.eventSeq = 0;
    app.selectedCustomerId = null;
    app.selectedBowlNo = null;
    app.notices = [];
    app.connectionLost = false;
    app.screen = 'game';
    receiveState(res.data);
    updateDevPanel();
    pollLoop(app.gameId);
  }

  /** 200ミリ秒ごとに状態を取る（基本設計 4章）。失敗しても問い合わせを続ける（3.4）。 */
  async function pollLoop(gameId) {
    while (app.gameId === gameId) {
      const startedAt = performance.now();
      const res = await api('GET', gamePath('?since=' + app.eventSeq));
      if (app.gameId !== gameId) return;
      if (res.ok) {
        app.connectionLost = false;
        receiveState(res.data);
      } else if (res.status === 404) {
        leaveGame('営業が見つかりません。タイトルに戻りました');
        return;
      } else {
        app.connectionLost = true;
        render();
      }
      if (app.state && app.state.phase === 'GAME_OVER') {
        onGameOver();
        return;
      }
      await sleep(Math.max(0, POLL_INTERVAL_MS - (performance.now() - startedAt)));
    }
  }

  /**
   * ゲームの操作を送る。成功したら操作後の状態を描く。断られたら（409）detail を知らせの欄に出す（8.6、8.7）。
   *
   * @returns 成功したか
   */
  async function act(method, suffix, body) {
    if (!app.gameId) return false;
    const gameId = app.gameId;
    const res = await api(method, gamePath(suffix), body);
    if (app.gameId !== gameId) return false;
    if (res.ok) {
      receiveState(res.data);
      return true;
    }
    if (res.status === 409 && res.data && res.data.detail) {
      notify(res.data.detail, 'info');
    } else if (res.status === 0) {
      notify('通信できませんでした', 'info');
    } else {
      notify((res.data && res.data.detail) || 'うまくいきませんでした', 'info');
    }
    render();
    return false;
  }

  /** 状態を受け取る。出来事があれば（「状態を取る」の返事だけ）知らせを作る。 */
  function receiveState(state) {
    // 止まったら、ドラッグの途中でも取り消す（止まっている間はゲームの操作を受け付けない）
    if (state.phase !== 'RUNNING' && app.drag) cancelDrag();
    app.state = state;
    app.stateAt = performance.now();
    if (Array.isArray(state.events)) {
      state.events.forEach(onEvent);
      app.eventSeq = Math.max(app.eventSeq, state.lastEventSeq);
    }
    reconcileSelection();
    render();
  }

  /** 出来事ごとの画面の反応。ストーリーごとに足していく。 */
  /**
   * 出来事から得点とアウトの知らせを作る（8.7）。知らせるのは点数が動いた出来事とアウトだけ。
   * 3アウト目の知らせは結果の画面に替わるまでの間に出る。
   */
  function onEvent(event) {
    switch (event.type) {
      case 'NOODLE_SOGGY_PENALTY':
        notify(formatPoints(event.points) + ' 麺の伸び（ざる' + event.zaru + '）', 'minus');
        break;
      case 'SERVE_CORRECT':
        notify(formatPoints(event.points) + ' 提供（席' + event.seat + '）', 'plus');
        break;
      case 'SERVE_WRONG':
        notify(formatPoints(event.points) + ' 誤提供（席' + event.seat + '）', 'minus');
        break;
      case 'DEADLINE_OUT':
        notify('アウト 席' + event.seat + 'のお客さんが帰った', 'out');
        break;
      default:
        break;
    }
  }

  /** 点数に符号を付ける。+100、−5。0 には付けない。 */
  function formatPoints(points) {
    if (points === 0) return '0';
    return points < 0 ? '−' + Math.abs(points) : '+' + points;
  }

  /** 選んでいる客や丼がなくなったら選択を解く（8.3）。 */
  function reconcileSelection() {
    const state = app.state;
    if (!state) return;
    if (app.selectedCustomerId && !findSeatOf(app.selectedCustomerId)) {
      app.selectedCustomerId = null;
    }
  }

  /** 客にひも付いた丼。なければ null。 */
  function bowlOfCustomer(customerId) {
    if (!app.state || !customerId) return null;
    return app.state.bowls.find((bowl) => bowl.state === 'ASSIGNED' && bowl.customerId === customerId) || null;
  }

  function selectedBowl() {
    if (!app.state || app.selectedBowlNo === null) return null;
    return app.state.bowls.find((bowl) => bowl.no === app.selectedBowlNo) || null;
  }

  function findSeatOf(customerId) {
    if (!app.state || !customerId) return null;
    return app.state.seats.find((seat) => seat.customer && seat.customer.id === customerId) || null;
  }

  /**
   * 3アウトで終わった。「営業終了」を重ねて出し、少し待ってから結果の画面に替える。
   * ハイスコアはこの時点で比べて保存する（初めての営業なら、そのスコアがハイスコアになる）。
   */
  function onGameOver() {
    const state = app.state;
    const previous = loadHighScore();
    const updated = previous === null || state.score > previous;
    if (updated) saveHighScore(state.score);
    app.result = {
      score: state.score,
      servedCount: state.servedCount,
      outs: state.outs,
      breakdown: state.result,
      highScore: updated ? state.score : previous,
      updated,
    };
    cancelDrag();
    render();
    const gameId = app.gameId;
    setTimeout(() => {
      if (app.gameId !== gameId) return;
      app.gameId = null;
      app.state = null;
      updateDevPanel();
      showScreen('result');
    }, GAME_OVER_DELAY_MS);
  }

  /** 保存したハイスコア。まだないか、読めなければ null。 */
  function loadHighScore() {
    try {
      const value = window.localStorage.getItem(HIGH_SCORE_KEY);
      return value === null || !/^-?[0-9]+$/.test(value) ? null : Number(value);
    } catch (e) {
      return null;
    }
  }

  function saveHighScore(score) {
    try {
      window.localStorage.setItem(HIGH_SCORE_KEY, String(score));
    } catch (e) {
      // 保存できない設定のブラウザーでは、ハイスコアを残さない
    }
  }

  function leaveGame(message) {
    app.gameId = null;
    app.state = null;
    app.screen = 'title';
    cancelDrag();
    updateDevPanel();
    if (message) notify(message, 'info');
    render();
  }

  // ---- 問い合わせの合間を補う（基本設計 4章、詳細設計 8.3） ----

  /** 最後に状態を受け取ってから、ゲーム内の時間がどれだけ進んだはずか。手動の時計では補わない。 */
  function interpolatedMs(phase) {
    const state = app.state;
    if (!state || state.clock !== 'REAL' || app.connectionLost || state.phase !== phase) return 0;
    return Math.min(performance.now() - app.stateAt, MAX_INTERPOLATION_MS);
  }

  /** ゲーム内の時間が進むほど減る値（期限、ゆでの残り）。 */
  function decreasing(ms) {
    return ms - interpolatedMs('RUNNING');
  }

  /** ゲーム内の時間が進むほど増える値（ゆで上がってからの時間）。 */
  function increasing(ms) {
    return ms + interpolatedMs('RUNNING');
  }

  // ---- 知らせ（8.7） ----

  /** 知らせを出す。新しいものを上に積み、それぞれ1.5秒で消す。あふれたら古いものから消す。 */
  function notify(text, tone) {
    const notice = { id: Math.random(), text, tone: tone || 'minus' };
    app.notices.unshift(notice);
    app.notices = app.notices.slice(0, NOTICE_MAX);
    setTimeout(() => {
      app.notices = app.notices.filter((n) => n !== notice);
      render();
    }, NOTICE_MS);
  }

  const SWIPE_HINT = '具材は丼へスワイプして入れます';

  /** 具材のボタンを押しただけのときの案内（8.6、NIN-66）。得点の知らせを押し出さないように、出ている間は重ねない。 */
  function hintSwipe() {
    if (app.notices.some((notice) => notice.text === SWIPE_HINT)) return;
    notify(SWIPE_HINT, 'info');
    render();
  }

  // ---- 配置と拡大・縮小（8.2） ----

  /** 横長の画面（スマホの横、PC）は横用、縦長は縦用。 */
  function chooseLayout() {
    return viewportEl.clientWidth >= viewportEl.clientHeight ? 'landscape' : 'portrait';
  }

  function fitStage() {
    const layout = chooseLayout();
    if (layout !== app.layout) {
      // 向きを変えても営業は止めない。ドラッグの途中なら取り消す（8.2）。
      cancelDrag();
      app.layout = layout;
      stage.className = 'layout-' + layout;
      regionCache.clear();
      stage.innerHTML = '';
      skeletonKey = null;
    }
    const size = LAYOUTS[layout];
    app.scale = Math.min(viewportEl.clientWidth / size.w, viewportEl.clientHeight / size.h);
    stage.style.transform = 'scale(' + app.scale + ')';
    render();
  }

  // ---- 描く ----

  /** 場所ごとに、前回描いた中身を覚えておく。同じなら描き直さない。 */
  const regionCache = new Map();
  let skeletonKey = null;

  function render() {
    if (!app.layout) return;
    const key = app.screen === 'game' ? 'game-' + app.layout : app.screen;
    if (key !== skeletonKey) {
      stage.innerHTML = app.screen === 'game' ? gameSkeleton(app.layout) : '<div data-region="screen"></div>';
      regionCache.clear();
      skeletonKey = key;
    }
    const regions = app.screen === 'game' ? gameRegions() : { screen: renderScreen() };
    Object.keys(regions).forEach((name) => setRegion(name, regions[name]));
  }

  function setRegion(name, html) {
    if (regionCache.get(name) === html) return;
    const el = stage.querySelector('[data-region="' + name + '"]');
    if (!el) return;
    el.innerHTML = html;
    regionCache.set(name, html);
  }

  /** 営業画面以外の画面（基本設計 6.1）。 */
  function renderScreen() {
    switch (app.screen) {
      case 'rules':
        return renderRules();
      case 'result':
        return renderResult();
      default:
        return renderTitle();
    }
  }

  function renderTitle() {
    return '<div class="screen title-screen">'
      + '<p class="title-sub">ゲーム性検証プロトタイプ</p>'
      + '<h1 class="title-logo">ニンニク<br>入れますか？</h1>'
      + '<div class="title-bowl">' + window.drawBowl({ w: 160, yasai: 'MASHI', ninniku: 'FUTSU', abura: 'MASHI', karame: 'true' }) + '</div>'
      + '<p class="title-high">ハイスコア <b>' + (loadHighScore() === null ? '―' : formatScore(loadHighScore())) + '</b></p>'
      + '<div class="title-buttons">'
      + '<button class="btn btn-primary" data-tap="start">スタート</button>'
      + '<button class="btn btn-secondary" data-tap="rules">ルール説明</button>'
      + '</div>'
      + renderNotices()
      + '</div>';
  }

  /**
   * 結果の画面（基本設計 6.1）。スコア、提供杯数、ハイスコア（更新したか）、失点の理由ごとの回数と点数、アウトの回数。
   * 内訳はサーバーが出来事から数えた result をそのまま出す（受け入れ条件 12）。
   */
  function renderResult() {
    const r = app.result;
    const b = r.breakdown;
    const rows = [
      ['基本点', '提供 ' + r.servedCount + '杯', formatPoints(b.baseTotal)],
      ['麺の伸び', b.penalties.NOODLE_SOGGY.count + '杯', formatPoints(b.penalties.NOODLE_SOGGY.points)],
      ['誤提供', b.penalties.SERVE_WRONG.count + '回', formatPoints(b.penalties.SERVE_WRONG.points)],
    ];
    return '<div class="screen result-screen">'
      + '<h2 class="result-title">営業終了</h2>'
      + '<div class="result-score"><span class="result-label">スコア</span><b>' + formatScore(r.score) + '</b>'
      + (r.updated ? '<span class="result-new">ハイスコア更新！</span>' : '') + '</div>'
      + '<p class="result-sub">提供杯数 <b>' + r.servedCount + '杯</b>　ハイスコア <b>' + formatScore(r.highScore) + '</b></p>'
      + '<table class="result-table"><tbody>'
      + rows.map((row) => '<tr><th>' + row[0] + '</th><td>' + row[1] + '</td><td class="pts">' + row[2] + '</td></tr>').join('')
      + '<tr class="out"><th>アウト</th><td>提供期限切れ ' + b.outs.DEADLINE + '回</td><td></td></tr>'
      + '</tbody></table>'
      + '<div class="title-buttons">'
      + '<button class="btn btn-primary" data-tap="start">もう一度</button>'
      + '<button class="btn btn-secondary" data-tap="title">タイトルへ</button>'
      + '</div>'
      + '</div>';
  }

  /** ルール説明（要件定義書 5章の仮置き: チュートリアルの代わりに1画面で説明する）。 */
  function renderRules() {
    const items = [
      ['客', 'お客さんが空いている席に座ります。注文票には「小」とトッピングだけが書いてあります。'],
      ['ゆでる', '空のざるを押すと麺をゆでます（20秒）。「取れる」になったら食べごろです。'],
      ['盛る', 'ざるを丼へスワイプして注文票を押すと、お客さんが決まってコール（ヤサイ・ニンニク・アブラ・カラメ）が出ます。先に注文票を押してからでもかまいません。'],
      ['具材', '具材のボタンを丼へスワイプ。コールの欄は、合っていれば緑、違えば赤。赤い枠を押すと外せます。'],
      ['出す', '丼をお客さんの席へスワイプ。正解は +100、誤提供は −50 で、どちらでもすぐ帰ります。'],
      ['失点', '麺はゆで上がりから15秒を過ぎると1秒ごとに −5。鍋のゴミ箱へ捨てられます。'],
      ['アウト', '提供期限を15秒過ぎるとお客さんが帰り、1アウト。3アウトで営業終了です。'],
    ];
    return '<div class="screen rules-screen">'
      + '<h2 class="rules-title">ルール説明</h2>'
      + '<dl class="rules-list">' + items.map((item) => '<dt>' + item[0] + '</dt><dd>' + item[1] + '</dd>').join('') + '</dl>'
      + '<button class="btn btn-secondary" data-tap="title">タイトルへ</button>'
      + '</div>';
  }

  /** 営業画面の骨組み。縦と横で並べ方が違う（8.2）。 */
  function gameSkeleton(layout) {
    if (layout === 'portrait') {
      return '<div class="game">'
        + '<div data-region="topbar"></div>'
        + '<div data-region="notices"></div>'
        + '<div data-region="seats"></div>'
        + '<div class="kitchen"><div data-region="pot"></div>'
        + '<div class="bench"><div data-region="benchHead"></div><div data-region="bowls"></div></div></div>'
        + '<div data-region="callbar"></div>'
        + '<div data-region="ingredients"></div>'
        + '</div><div data-region="overlay"></div>';
    }
    return '<div class="game">'
      + '<div data-region="seats"></div>'
      + '<div class="middle"><div data-region="pot"></div>'
      + '<div class="bench"><div data-region="benchHead"></div><div data-region="bowls"></div><div data-region="callbar"></div></div></div>'
      + '<div class="right"><div data-region="topbar"></div><div data-region="notices"></div><div data-region="ingredients"></div></div>'
      + '</div><div data-region="overlay"></div>';
  }

  function gameRegions() {
    return {
      topbar: renderTopbar(),
      notices: renderNotices(),
      seats: renderSeats(),
      pot: renderPot(),
      benchHead: renderBenchHead(),
      bowls: renderBowls(),
      callbar: renderCallbar(),
      ingredients: renderIngredients(),
      overlay: renderOverlay(),
    };
  }

  function renderTopbar() {
    const state = app.state;
    let dots = '';
    for (let i = 0; i < 3; i++) {
      dots += '<span class="out-dot' + (i < state.outs ? ' on' : '') + '"></span>';
    }
    return '<div class="topbar">'
      + '<div class="score"><span class="score-label">スコア</span><span class="score-value">' + formatScore(state.score) + '</span></div>'
      + '<div class="outs" aria-label="アウト ' + state.outs + '"><span class="outs-label">アウト</span>' + dots + '</div>'
      + '<button class="round-btn" aria-label="一時停止" data-tap="pause">'
      + '<svg width="18" height="18" viewBox="0 0 18 18" aria-hidden="true"><rect x="3" y="2" width="4" height="14" rx="1" fill="#F6EBD3"></rect><rect x="11" y="2" width="4" height="14" rx="1" fill="#F6EBD3"></rect></svg>'
      + '</button></div>';
  }

  function renderNotices() {
    return '<div class="notices"><div class="notice-stack">'
      + app.notices.map((n) => '<span class="notice ' + n.tone + '">' + escapeHtml(n.text) + '</span>').join('')
      + '</div></div>';
  }

  /** 席6つ。左の列が席1〜3、右の列が席4〜6（8.2）。 */
  function renderSeats() {
    const seats = app.state.seats;
    const column = (from) => '<div class="seat-col">' + seats.slice(from, from + 3).map(renderSeat).join('') + '</div>';
    return '<div class="seats">' + column(0) + column(3) + '</div>';
  }

  /**
   * 麺を入れてコールが分かった注文票の中身（8.3、NIN-63）。
   * 1段目に「小」とトッピングの絵、その下にコール（ヤサイ・ニンニク・アブラ・カラメ）を「絵＋量」で2列に並べる。
   * 頼まれていないカラメは出さない。合っているかの色は付けない（判定はコールの欄で見る）。
   */
  function renderTicketCall(customer) {
    const order = customer.order;
    const toppings = INGREDIENTS.filter((ingredient) => ingredient.topping && order[ingredient.key]);
    const toppingIcons = toppings.length
      ? toppings.map((ingredient) => icon(ingredient.icon, 14)).join('')
      : '<span class="no-topping">トッピングなし</span>';
    const calls = INGREDIENTS.filter((ingredient) => !ingredient.topping && order[ingredient.key]).map((ingredient) => {
      const amount = order[ingredient.key];
      const text = ingredient.call ? AMOUNT_NAMES[amount] : ingredient.name;
      return '<div class="tcall">' + icon(ingredient.icon, 13) + amountText(ingredient.call ? amount : null, text) + '</div>';
    }).join('');
    return '<div class="ticket-body called">'
      + '<div class="ticket-top"><span class="size small">小</span><span class="topping-icons">' + toppingIcons + '</span></div>'
      + '<div class="ticket-calls">' + calls + '</div></div>';
  }

  /** 注文票（8.3）。麺を入れるまでは「小」とトッピングだけを出し、麺を入れたらコールも出す（2章、NIN-63）。 */
  function renderSeat(seat) {
    const customer = seat.customer;
    if (!customer) {
      return '<div class="seat-empty">席' + seat.no + '　空席</div>';
    }
    const rules = app.state.rules;
    const remaining = decreasing(customer.deadlineRemainingMs);
    const overdue = remaining < 0;
    const ratio = overdue
      ? Math.min(1, -remaining / rules.leaveAfterOverdueMs)
      : Math.min(1, remaining / customer.deadlineMs);
    const timeText = overdue ? '超過 ' + floorSeconds(-remaining) + '秒' : ceilSeconds(remaining) + '秒';
    const toppings = INGREDIENTS.filter((ingredient) => ingredient.topping && customer.order[ingredient.key]);
    const toppingHtml = toppings.length
      ? toppings.map((ingredient) => '<div class="topping">' + icon(ingredient.icon, app.layout === 'portrait' ? 16 : 18)
        + '<span>' + ingredient.name + '</span></div>').join('')
      : '<span class="no-topping">' + (app.layout === 'portrait' ? 'トッピングなし' : 'なし') + '</span>';
    const called = bowlOfCustomer(customer.id) !== null;
    const callText = called
      ? '、コール ' + INGREDIENTS.filter((ingredient) => !ingredient.topping && customer.order[ingredient.key])
        .map((ingredient) => ingredient.name + (ingredient.call ? AMOUNT_NAMES[customer.order[ingredient.key]] : '')).join(' ')
      : '';
    const label = '席' + seat.no + '、' + (overdue ? '提供期限を' + timeText.replace('超過 ', '') + '超過' : '残り' + timeText)
      + '、ラーメン小、トッピング ' + (toppings.length ? toppings.map((ingredient) => ingredient.name).join(' ') : 'なし') + callText;
    const body = called
      ? renderTicketCall(customer)
      : '<div class="ticket-body"><span class="size">小</span><div class="toppings">' + toppingHtml + '</div></div>';
    const cls = 'ticket'
      + (app.selectedCustomerId === customer.id ? ' selected' : '')
      + (isDragging('bowl') && isHover('seat', 'customer', customer.id) ? ' drop-hover' : '');
    return '<div class="' + cls + '" role="group" aria-label="' + label + '" data-tap="ticket" data-drop="seat"'
      + ' data-seat="' + seat.no + '" data-customer="' + customer.id + '">'
      + '<div class="ticket-head"><span class="seat-no">席' + seat.no + '</span>'
      + '<div class="bar' + (overdue ? ' over' : '') + '"><i style="width:' + (ratio * 100).toFixed(1) + '%"></i></div>'
      + '<span class="time' + (overdue ? ' over' : '') + '">' + timeText + '</span></div>'
      + body
      + '</div>';
  }

  function trashIcon() {
    return '<svg width="12" height="14" viewBox="0 0 12 14" aria-hidden="true"><path d="M1 3 H11 M4 3 V1 H8 V3 M2.5 3 L3.2 13 H8.8 L9.5 3" fill="none" stroke="#E3E7E9" stroke-width="1.4"></path></svg>';
  }

  function renderPot() {
    const hover = isDragging('zaru') && isHover('pot-trash') ? ' drop-hover' : '';
    return '<div class="pot">'
      + '<div class="panel-head"><span class="pot-title">鍋</span>'
      + '<button class="trash' + hover + '" aria-label="鍋のゴミ箱" data-drop="pot-trash">' + trashIcon() + 'ゴミ箱</button></div>'
      + '<div class="pot-water">' + app.state.zarus.map(renderZaru).join('') + '</div></div>';
  }

  // ざるの絵（見本 game-portrait.html のテボ）。柄と網は共通で、中身と輪の色が状態で変わる。
  const ZARU_HANDLE = '<path d="M47 18 L52 13" stroke="#C9D1D5" stroke-width="3.5" stroke-linecap="round"></path>'
    + '<path d="M52 13 L63 2" stroke="#7A5232" stroke-width="5" stroke-linecap="round"></path>';
  const ZARU_MESH = '<circle cx="31" cy="35" r="25" fill="url(#mesh)" opacity="0.55"></circle>'
    + '<circle cx="31" cy="35" r="25" fill="none" stroke="#D5DCDF" stroke-width="3"></circle>';
  const NOODLE_PATH = 'M14 29 q5 -5 10 0 t10 0 t10 0 t6 0 M12 36 q5 -5 10 0 t10 0 t10 0 t8 0 M14 43 q5 -5 10 0 t10 0 t10 0 t6 0 M20 50 q5 -4 10 0 t10 0';
  const SOGGY_PATH = 'M13 30 q6 -6 12 0 t12 0 t12 0 M11 38 q6 -6 12 0 t12 0 t12 0 t6 0 M15 46 q6 -5 12 0 t12 0 t10 0';
  const ZARU_INSIDE = {
    EMPTY: '<circle cx="31" cy="35" r="25" fill="#2F4A55"></circle><circle cx="31" cy="35" r="24" fill="#6FA3B8" opacity="0.18"></circle>',
    BOILING: '<circle cx="31" cy="35" r="25" fill="#2F4A55"></circle>'
      + '<path d="' + NOODLE_PATH + '" stroke="#EDE4C6" stroke-width="2.6" fill="none" stroke-linecap="round" opacity="0.7"></path>'
      + '<circle cx="31" cy="35" r="24" fill="#6FA3B8" opacity="0.28"></circle>'
      + '<g class="bubbles"><circle cx="21" cy="27" r="2" fill="none" stroke="#FFFFFF" opacity="0.7"></circle>'
      + '<circle cx="40" cy="44" r="1.6" fill="none" stroke="#FFFFFF" opacity="0.7"></circle>'
      + '<circle cx="37" cy="24" r="1.2" fill="none" stroke="#FFFFFF" opacity="0.7"></circle></g>',
    READY: '<circle cx="31" cy="35" r="25" fill="#3A3F42"></circle>'
      + '<path d="' + NOODLE_PATH + '" stroke="#C99E3E" stroke-width="3.8" fill="none" stroke-linecap="round"></path>'
      + '<path d="' + NOODLE_PATH + '" stroke="#F6DA8E" stroke-width="2.2" fill="none" stroke-linecap="round"></path>',
    SOGGY: '<circle cx="31" cy="35" r="25" fill="#3A3F42"></circle>'
      + '<path d="' + SOGGY_PATH + '" stroke="#9C7838" stroke-width="6" fill="none" stroke-linecap="round"></path>'
      + '<path d="' + SOGGY_PATH + '" stroke="#CFAE68" stroke-width="3.6" fill="none" stroke-linecap="round"></path>',
  };
  const ZARU_RING = { READY: '#4CC45A', SOGGY: '#F0473C' };
  const STEAM = '<path class="steam" d="M20 9 q-3 -4 0 -8 M31 8 q-3 -4 0 -7 M42 9 q-3 -4 0 -8" stroke="#E6EEF1" stroke-width="1.8" fill="none" opacity="0.75" stroke-linecap="round"></path>';

  /** ざる（8.4）。札には次にすることを出し、下に時間の目盛りを出す。 */
  function renderZaru(zaru) {
    const rules = app.state.rules;
    const size = app.layout === 'portrait' ? 54 : 52;
    const state = zaru.state;
    let tag;
    let label;
    if (state === 'BOILING') {
      const remaining = ceilSeconds(decreasing(zaru.boilRemainingMs));
      tag = 'あと' + remaining + '秒';
      label = 'ゆで中、ゆで上がりまであと' + remaining + '秒';
    } else if (state === 'READY') {
      tag = '取れる';
      label = 'ゆで上がり、あと' + ceilSeconds(rules.soggyGraceMs - increasing(zaru.boiledElapsedMs)) + '秒で伸び始める';
    } else if (state === 'SOGGY') {
      tag = '伸び中';
      label = '伸び中、あと' + ceilSeconds(rules.autoDiscardMs - increasing(zaru.boiledElapsedMs)) + '秒で廃棄';
    } else {
      tag = '押してゆでる';
      label = '空、押すとゆで始める';
    }
    const ring = ZARU_RING[state] ? '<circle cx="31" cy="35" r="29" fill="none" stroke="' + ZARU_RING[state] + '" stroke-width="3.5"></circle>' : '';
    // 描き直すたびに動きが最初に戻らないよう、時計に合わせて動きの途中から始める
    const phase = state === 'BOILING' ? 'style="animation-delay:-' + ((performance.now() % 4800) / 1000).toFixed(1) + 's"' : '';
    const svg = '<svg width="' + size + '" height="' + size + '" viewBox="0 0 66 66" aria-hidden="true" class="zaru-svg" ' + phase + '>'
      + (state === 'BOILING' ? STEAM : '') + ring + ZARU_HANDLE + ZARU_INSIDE[state] + ZARU_MESH + '</svg>';
    const dragging = app.drag && app.drag.kind === 'zaru' && app.drag.data.no === String(zaru.no);
    const attrs = state === 'EMPTY'
      ? ' data-tap="boil" data-no="' + zaru.no + '"'
      : ' data-drag="zaru" data-no="' + zaru.no + '"';
    return '<button class="zaru' + (dragging ? ' dragging' : '') + '" aria-label="ざる' + zaru.no + '、' + label + '"' + attrs + '>'
      + '<div class="zaru-pic" style="width:' + size + 'px;height:' + size + 'px">' + svg
      + '<span class="zaru-tag tag-' + state.toLowerCase() + '">' + tag + '</span></div>'
      + renderZaruScale(zaru) + '</button>';
  }

  /**
   * 時間の目盛り。ゆで（青）→ 取れる（緑）→ 伸び（赤）の帯に、今の位置を白い印で示す。
   * 帯の長さは状態の rules から決め、画面に数字を書き込まない（8.4）。
   */
  function renderZaruScale(zaru) {
    const rules = app.state.rules;
    const width = app.layout === 'portrait' ? 60 : 58;
    const parts = [rules.boilMs, rules.soggyGraceMs, rules.autoDiscardMs - rules.soggyGraceMs];
    const total = rules.boilMs + rules.autoDiscardMs;
    const current = { BOILING: 0, READY: 1, SOGGY: 2 }[zaru.state];
    const segment = (cls, flex, index) => '<span class="' + cls + (index === current ? ' now' : '') + '" style="flex:' + flex + '"></span>';
    let position = null;
    if (zaru.state === 'BOILING') {
      position = (rules.boilMs - Math.max(0, decreasing(zaru.boilRemainingMs))) / total;
    } else if (zaru.state === 'READY' || zaru.state === 'SOGGY') {
      position = (rules.boilMs + Math.min(rules.autoDiscardMs, increasing(zaru.boiledElapsedMs))) / total;
    }
    const marker = position === null ? '' : '<span class="marker" style="left:calc(' + (position * 100).toFixed(1) + '% - 1.5px)"></span>';
    return '<div class="scale' + (position === null ? ' idle' : '') + '" aria-hidden="true" style="width:' + width + 'px">'
      + segment('s-boil', parts[0], 0) + segment('s-ready', parts[1], 1) + segment('s-soggy', parts[2], 2) + marker + '</div>';
  }

  /** 作業台の見出し。横では「席1のコール」の札をここに出す（8.5）。札は表示だけ。 */
  function renderBenchHead() {
    let tag = '';
    if (app.layout === 'landscape') {
      const call = callTarget();
      if (call) {
        tag = call.abandoned
          ? '<span class="call-tag gone">退店</span>'
          : '<span class="call-tag">席' + call.seatNo + 'のコール</span>';
      }
    }
    const hover = isDragging('bowl') && isHover('bench-trash') ? ' drop-hover' : '';
    return '<div class="panel-head"><div class="bench-head-left"><span class="bench-title">作業台</span>' + tag + '</div>'
      + '<button class="trash' + hover + '" aria-label="作業台のゴミ箱" data-drop="bench-trash">' + trashIcon() + 'ゴミ箱</button></div>';
  }

  function renderBowls() {
    return '<div class="bowls">' + app.state.bowls.map(renderBowl).join('') + '</div>';
  }

  function bowlWidth() {
    return app.layout === 'portrait' ? 74 : 66;
  }

  /** 丼の中身を、丼の絵の関数（bowl.js）に渡す形にする。 */
  function bowlPicture(bowl) {
    if (bowl.state === 'EMPTY') {
      return window.drawBowl({ w: bowlWidth(), soup: 'false' });
    }
    const ing = bowl.ingredients;
    const on = (key) => (ing[key] ? 'true' : 'false');
    return window.drawBowl({
      w: bowlWidth(),
      yasai: ing.YASAI || 'NASHI',
      ninniku: ing.NINNIKU || 'NASHI',
      abura: ing.ABURA || 'NASHI',
      karame: on('KARAME'),
      tamanegi: on('TAMANEGI'),
      cheese: on('CHEESE'),
      uzura: on('UZURA'),
    });
  }

  /** 作業台の丼（8.5）。ひも付いた客の席番号を出し、客が帰った丼は灰色にして「退店」と出す。 */
  function renderBowl(bowl) {
    const selected = app.selectedBowlNo === bowl.no;
    const hover = (isDragging('zaru') || isDragging('ingredient')) && isHover('bowl', 'no', bowl.no);
    const dragging = isDragging('bowl') && app.drag.data.no === String(bowl.no);
    let tag;
    let shade = '';
    let label;
    if (bowl.state === 'ASSIGNED') {
      const seat = findSeatOf(bowl.customerId);
      const seatNo = seat ? seat.no : '?';
      tag = '<span class="bowl-tag' + (selected ? ' sel' : '') + '">席' + seatNo + '</span>';
      label = '丼' + bowl.no + '、席' + seatNo + 'のお客さんの丼';
    } else if (bowl.state === 'UNASSIGNED') {
      tag = '<span class="bowl-tag unassigned' + (selected ? ' sel' : '') + '">席？</span>';
      label = '丼' + bowl.no + '、お客さんが決まっていない丼。注文票を押すと決まる';
    } else if (bowl.state === 'ABANDONED') {
      shade = '<div class="shade"></div>';
      tag = '<span class="bowl-tag gone">退店</span>';
      label = '丼' + bowl.no + '、退店';
    } else {
      tag = '<span class="bowl-tag empty">空の丼</span>';
      label = '丼' + bowl.no + '、空の丼';
    }
    const cls = 'bowl-slot' + (selected ? ' selected' : '') + (hover ? ' drop-hover' : '') + (dragging ? ' dragging' : '');
    const drag = bowl.state === 'EMPTY' ? '' : ' data-drag="bowl"';
    return '<div class="' + cls + '" role="group" aria-label="' + label + '" data-drop="bowl" data-tap="bowl"' + drag
      + ' data-no="' + bowl.no + '">' + bowlPicture(bowl) + shade + tag + '</div>';
  }

  /**
   * コールの欄に出すもの。選んでいる丼に麺が入っていれば、その丼。
   * ひも付いた客の注文（order）と、丼の中身を返す。退店の丼は注文がない（8.5）。
   */
  function callTarget() {
    const bowl = selectedBowl();
    if (!bowl || bowl.state === 'EMPTY') return null;
    if (bowl.state === 'ABANDONED') {
      return { bowl, abandoned: true, order: null, seatNo: null };
    }
    const seat = findSeatOf(bowl.customerId);
    if (!seat) return null;
    return { bowl, abandoned: false, order: seat.customer.order, seatNo: seat.no };
  }

  /** コールの欄（8.5）。コール4つとトッピング3つを「絵＋量」で並べ、間に区切りの線を引く。 */
  function renderCallbar() {
    const call = callTarget();
    if (!call) {
      const bowl = selectedBowl();
      const text = bowl && bowl.state === 'UNASSIGNED'
        ? '注文票を押すと、この丼のお客さんが決まってコールが出ます'
        : '麺を丼に入れて注文票を押すと、コールが出ます';
      return '<div class="callbar inactive"><span class="call-empty">' + text + '</span></div>';
    }
    let head = '';
    if (app.layout === 'portrait') {
      head = call.abandoned
        ? '<div class="call-label"><span class="bowl-tag-inline gone">退店</span><span class="call-word gone">中身</span></div>'
        : '<div class="call-label"><span class="bowl-tag-inline">席' + call.seatNo + '</span><span class="call-word">コール</span></div>';
    }
    const cells = INGREDIENTS.map((ingredient) => renderCallCell(call, ingredient)).join('');
    return '<div class="callbar' + (call.abandoned ? ' abandoned' : '') + '" role="group" aria-label="' + callLabel(call) + '">'
      + head + '<div class="call-cells">' + cells + '</div></div>';
  }

  /**
   * 具材1つぶんの欄。注文の量を出し、背景の色で丼の中身と合っているかを示す（8.5）。
   * 頼まれていないのに入っている具材は赤い枠のボタンにし、押すと外す（8.6）。
   * 退店の丼は注文がないので、丼の中身を色なしで出す。
   */
  function renderCallCell(call, ingredient) {
    const first = ingredient.key === 'TAMANEGI' ? ' first-topping' : '';
    const inBowl = call.bowl.ingredients[ingredient.key];
    if (call.abandoned) {
      const text = inBowl ? (ingredient.call ? AMOUNT_NAMES[inBowl] : 'あり') : '―';
      return '<div class="cell' + first + (inBowl ? '' : ' faded') + '">' + icon(ingredient.icon, 20) + amountText(inBowl, text) + '</div>';
    }
    const ordered = call.order[ingredient.key];
    const text = ordered ? (ingredient.call ? AMOUNT_NAMES[ordered] : 'あり') : '―';
    const judge = !inBowl ? '' : inBowl === ordered ? ' ok' : ' ng';
    const inner = icon(ingredient.icon, 20) + amountText(ordered, text);
    if (!ordered && inBowl) {
      return '<button class="cell' + first + judge + '" data-tap="remove" data-bowl="' + call.bowl.no + '" data-ingredient="' + ingredient.key + '"'
        + ' aria-label="頼まれていない' + ingredient.name + 'を外す">' + inner + '</button>';
    }
    return '<div class="cell' + first + judge + (ordered ? '' : ' faded') + '">' + inner + '</div>';
  }

  /** 量の色: マシ・マシマシは赤茶、少なめは青、普通は細字（8.5）。 */
  function amountText(amount, text) {
    const tone = amount === 'MASHI' || amount === 'MASHIMASHI' ? ' more' : amount === 'SUKUNAME' ? ' less' : '';
    return '<span class="amt' + tone + '">' + text + '</span>';
  }

  function callLabel(call) {
    if (call.abandoned) {
      return '退店の丼' + call.bowl.no + 'の中身';
    }
    return '席' + call.seatNo + 'のコール。' + INGREDIENTS.map((ingredient) => {
      const amount = call.order[ingredient.key];
      return amount ? ingredient.name + (ingredient.call ? AMOUNT_NAMES[amount] : '') : null;
    }).filter(Boolean).join('、');
  }

  /** 具材のボタン。ヤサイ・ニンニク・アブラは量ごと、ほかにカラメとトッピング3種（基本設計 6.2）。 */
  function renderIngredients() {
    const portrait = app.layout === 'portrait';
    let html = '<div class="ingredients">';
    INGREDIENTS.filter((ingredient) => ingredient.call).forEach((ingredient) => {
      const label = '<span class="ing-label" style="color:' + ingredient.color + '">' + icon(ingredient.icon, 16) + ingredient.name + '</span>';
      const buttons = CALL_AMOUNTS.map((amount) => ingredientButton(ingredient, amount, AMOUNT_NAMES[amount])).join('');
      html += portrait ? label + buttons : label + '<div class="ing-row">' + buttons + '</div>';
    });
    const extras = INGREDIENTS.filter((ingredient) => !ingredient.call)
      .map((ingredient) => ingredientButton(ingredient, 'ARI', icon(ingredient.icon, 15) + ingredient.name)).join('');
    const extraLabel = '<span class="ing-label" style="color:#E6C9A8">その他</span>';
    html += portrait ? extraLabel + extras : extraLabel + '<div class="ing-row">' + extras + '</div>';
    return html + '</div>';
  }

  function ingredientButton(ingredient, amount, inner) {
    const drag = app.drag;
    const active = drag && drag.kind === 'ingredient' && drag.data.ingredient === ingredient.key && drag.data.amount === amount;
    const cls = 'ing-btn' + (ingredient.cls ? ' extra ' + ingredient.cls : '') + (active ? ' active' : '');
    return '<button class="' + cls + '" data-tap="ingredient" data-drag="ingredient" data-ingredient="' + ingredient.key + '" data-amount="' + amount + '"'
      + ' aria-label="' + ingredient.name + (ingredient.call ? AMOUNT_NAMES[amount] : '') + '。丼へドラッグして入れる">' + inner + '</button>';
  }

  /** カウントダウン、一時停止、通信切断は、営業画面の上に重ねて出す（8.7）。ストーリーごとに足す。 */
  function renderOverlay() {
    const state = app.state;
    if (app.connectionLost) {
      return '<div class="overlay"><p class="overlay-title">通信が切れました</p><p class="overlay-text">つながるまで待っています</p></div>';
    }
    if (state.phase === 'PAUSED') {
      return '<div class="overlay" aria-live="assertive"><p class="overlay-title">一時停止中</p>'
        + '<p class="overlay-text">' + PAUSE_TEXTS[state.pauseReason] + '</p>'
        + '<button class="btn btn-primary" data-tap="resume">再開</button>'
        + '<button class="btn btn-secondary" data-tap="quit">タイトルへ</button></div>';
    }
    if (state.phase === 'GAME_OVER') {
      return '<div class="overlay" aria-live="assertive"><p class="overlay-title">営業終了</p>'
        + '<p class="overlay-text">3アウトになりました</p></div>';
    }
    if (state.phase === 'COUNTDOWN') {
      const remaining = state.countdownRemainingMs - interpolatedMs('COUNTDOWN');
      return '<div class="overlay countdown" aria-live="assertive">'
        + '<p class="overlay-text">' + (state.gameTimeMs === 0 ? '営業開始まで' : '再開まで') + '</p>'
        + '<p class="countdown-num">' + Math.max(1, ceilSeconds(remaining)) + '</p>'
        + '<button class="btn btn-secondary" data-tap="pause">一時停止</button></div>';
    }
    return '';
  }

  // ---- 押す・ドラッグする（基本設計 6.3、詳細設計 8.6） ----

  /** 一時停止の理由ごとの説明（基本設計 3.4）。再開は、どの理由でも再開ボタンで行う。 */
  const PAUSE_TEXTS = {
    MANUAL: '再開すると、3秒のカウントダウンのあと続きから始まります',
    HIDDEN: '画面が隠れたので止めました。再開すると、3秒のカウントダウンのあと続きから始まります',
    DISCONNECTED: '通信が途切れたので止めました。再開すると、3秒のカウントダウンのあと続きから始まります',
  };

  /** 押したときの操作。data-tap の値で決まる。 */
  const TAPS = {
    start: () => startGame(),
    boil: (data) => act('POST', '/zarus/' + data.no + '/boil'),
    ticket: (data) => selectCustomer(data.customer),
    bowl: (data) => selectBowl(Number(data.no)),
    pause: () => pauseGame('MANUAL'),
    resume: () => act('POST', '/resume'),
    quit: () => leaveGame(),
    remove: (data) => putIngredient(Number(data.bowl), data.ingredient, 'NASHI'),
    ingredient: () => hintSwipe(),
    rules: () => showScreen('rules'),
    title: () => showScreen('title'),
  };

  /**
   * 注文票を選ぶ。その客が丼を持っていれば、コールの欄もその丼に切り替える（8.5）。
   * 客がまだ丼を持っておらず、客なしの丼があれば、その丼を客にひも付ける（NIN-64）。
   * ひも付ける丼は、選んでいる客なしの丼。選んでいなければ、番号がいちばん小さい客なしの丼（NIN-65）。
   */
  async function selectCustomer(customerId) {
    app.selectedCustomerId = customerId;
    const bowl = bowlOfCustomer(customerId);
    if (bowl) {
      app.selectedBowlNo = bowl.no;
      render();
      return;
    }
    const target = unassignedBowlToAssign();
    if (!target) {
      render();
      return;
    }
    const ok = await act('POST', '/bowls/' + target.no + '/assign', { customerId });
    if (ok) {
      app.selectedBowlNo = target.no;
    }
    render();
  }

  /** 注文票を押したときにひも付ける客なしの丼。なければ null。 */
  function unassignedBowlToAssign() {
    const selected = selectedBowl();
    if (selected && selected.state === 'UNASSIGNED') return selected;
    // 客なしの丼はどれも麺だけで中身が同じなので、どれに決めてもよい
    return app.state.bowls.find((bowl) => bowl.state === 'UNASSIGNED') || null;
  }

  /** 丼を選ぶ。コールの欄がその丼に切り替わる。 */
  function selectBowl(no) {
    app.selectedBowlNo = no;
    const bowl = selectedBowl();
    if (bowl && bowl.state === 'ASSIGNED') app.selectedCustomerId = bowl.customerId;
    if (bowl && bowl.state === 'UNASSIGNED') app.selectedCustomerId = null;
    render();
  }

  /**
   * 麺を丼に入れる（8.6）。注文票を選んでいて、その客がまだ丼を持っていなければ、その客にひも付ける。
   * そうでなければ客を選ばずに入れ、あとで注文票を押して客を選ぶ（NIN-64）。
   */
  async function plate(zaruNo, bowlNo) {
    const customerId = app.selectedCustomerId && !bowlOfCustomer(app.selectedCustomerId) ? app.selectedCustomerId : null;
    const body = customerId ? { bowl: bowlNo, customerId } : { bowl: bowlNo };
    const ok = await act('POST', '/zarus/' + zaruNo + '/plate', body);
    if (ok) {
      if (!customerId) app.selectedCustomerId = null;
      app.selectedBowlNo = bowlNo;
      render();
    }
  }

  /**
   * 一時停止する。カウントダウン中も止められる（受け入れ条件 18）。終わった営業やもう止まっている営業では送らない。
   * 画面が隠れたときは、ページが止まっても届くように keepalive を付ける（基本設計 3.4）。
   */
  function pauseGame(reason) {
    const state = app.state;
    if (!app.gameId || !state || (state.phase !== 'RUNNING' && state.phase !== 'COUNTDOWN')) return;
    if (reason === 'HIDDEN') {
      api('POST', gamePath('/pause'), { reason }, true);
      return;
    }
    act('POST', '/pause', { reason });
  }

  // 画面が隠れたら止める。戻っても自動では再開しない（基本設計 3.4）
  document.addEventListener('visibilitychange', () => {
    if (document.visibilityState === 'hidden') pauseGame('HIDDEN');
  });
  window.addEventListener('pagehide', () => pauseGame('HIDDEN'));

  /** 具材を入れる・直す・外す（NASHI）。入れた丼をコールの欄に出す。 */
  async function putIngredient(bowlNo, ingredient, amount) {
    const ok = await act('PUT', '/bowls/' + bowlNo + '/ingredients/' + ingredient, { amount });
    if (ok) {
      selectBowl(bowlNo);
    }
  }

  /** 丼を動かすときの札。「丼1（席3）」「丼2（退店）」。 */
  function bowlLabel(no) {
    const bowl = app.state.bowls.find((b) => b.no === no);
    if (bowl && bowl.state === 'ASSIGNED') {
      const seat = findSeatOf(bowl.customerId);
      return '丼' + no + '（席' + (seat ? seat.no : '?') + '）';
    }
    if (bowl && bowl.state === 'UNASSIGNED') return '丼' + no + '（席？）';
    return '丼' + no + '（退店）';
  }

  function showScreen(screen) {
    app.screen = screen;
    render();
  }

  /**
   * ドラッグできるもの。data-drag の値で決まる。
   * label: 指の下に付ける札。drop: 離した所（data-drop のある要素の data-* か null）での操作。
   */
  const DRAGS = {
    zaru: {
      label: (data) => '麺（ざる' + data.no + '）',
      drop: (data, target) => {
        if (target.drop === 'pot-trash') {
          act('DELETE', '/zarus/' + data.no);
        } else if (target.drop === 'bowl') {
          plate(data.no, Number(target.no));
        }
      },
    },
    bowl: {
      label: (data) => bowlLabel(Number(data.no)),
      drop: (data, target) => {
        if (target.drop === 'seat') {
          act('POST', '/bowls/' + data.no + '/serve', { customerId: target.customer });
        } else if (target.drop === 'bench-trash') {
          act('DELETE', '/bowls/' + data.no);
        }
      },
    },
    ingredient: {
      label: (data) => ingredientOf(data.ingredient).name + (ingredientOf(data.ingredient).call ? AMOUNT_NAMES[data.amount] : ''),
      drop: (data, target) => {
        if (target.drop === 'bowl') {
          putIngredient(Number(target.no), data.ingredient, data.amount);
        }
      },
    },
  };

  stage.addEventListener('pointerdown', (event) => {
    if (event.button !== 0 || app.press) return;
    const el = event.target.closest('[data-tap],[data-drag]');
    if (!el) return;
    event.preventDefault();
    app.press = {
      pointerId: event.pointerId,
      x: event.clientX,
      y: event.clientY,
      tap: el.dataset.tap || null,
      kind: el.dataset.drag || null,
      data: Object.assign({}, el.dataset),
    };
  });

  window.addEventListener('pointermove', (event) => {
    const press = app.press;
    if (!press || event.pointerId !== press.pointerId) return;
    if (!app.drag) {
      const moved = Math.hypot(event.clientX - press.x, event.clientY - press.y);
      if (!press.kind || moved < DRAG_THRESHOLD_PX || !DRAGS[press.kind]) return;
      startDrag(press);
    }
    moveDrag(event.clientX, event.clientY);
  });

  window.addEventListener('pointerup', (event) => {
    const press = app.press;
    if (!press || event.pointerId !== press.pointerId) return;
    app.press = null;
    if (app.drag) {
      finishDrag(event.clientX, event.clientY);
    } else if (press.tap && TAPS[press.tap]) {
      TAPS[press.tap](press.data);
    }
  });

  // スマホで長押ししたときのメニュー（コピーなど）を出さない。ドラッグの途中で出ると操作が止まる
  stage.addEventListener('contextmenu', (event) => event.preventDefault());

  window.addEventListener('pointercancel', (event) => {
    if (app.press && event.pointerId === app.press.pointerId) {
      cancelDrag();
    }
  });

  function startDrag(press) {
    const spec = DRAGS[press.kind];
    const ghost = document.createElement('div');
    ghost.className = 'drag-ghost';
    ghost.textContent = spec.label(press.data);
    document.body.appendChild(ghost);
    app.drag = { kind: press.kind, data: press.data, ghost, hover: null };
    render();
  }

  function moveDrag(x, y) {
    const drag = app.drag;
    const rect = drag.ghost.getBoundingClientRect();
    // 札は指の少し上に出し、指で隠れないようにする
    drag.ghost.style.transform = 'translate(' + (x - rect.width / 2) + 'px,' + (y - 30 * app.scale - rect.height) + 'px) scale(' + app.scale + ')';
    const target = dropTargetAt(x, y);
    const key = target ? JSON.stringify(target) : null;
    if (key !== drag.hoverKey) {
      drag.hover = target;
      drag.hoverKey = key;
      render();
    }
  }

  /** 離した所の data-drop の要素。何もない所なら null。 */
  function dropTargetAt(x, y) {
    const el = document.elementFromPoint(x, y);
    const target = el && el.closest('[data-drop]');
    return target && stage.contains(target) ? Object.assign({}, target.dataset) : null;
  }

  /** 何もない所で離したら、元の場所に戻り、何も起きない（基本設計 6.3）。 */
  function finishDrag(x, y) {
    const drag = app.drag;
    const target = dropTargetAt(x, y);
    endDrag();
    if (target) {
      DRAGS[drag.kind].drop(drag.data, target);
    }
  }

  function cancelDrag() {
    app.press = null;
    endDrag();
  }

  function endDrag() {
    if (!app.drag) return;
    app.drag.ghost.remove();
    app.drag = null;
    render();
  }

  function isDragging(kind) {
    return !!app.drag && app.drag.kind === kind;
  }

  /** ドラッグ中、指の下にある行き先か。行き先の枠を強調するのに使う。 */
  function isHover(drop, attr, value) {
    const hover = app.drag && app.drag.hover;
    return !!hover && hover.drop === drop && (attr === undefined || hover[attr] === String(value));
  }

  // ---- 開発用の時計の操作（手動の時計のときだけ） ----

  function updateDevPanel() {
    const manual = app.state && app.state.clock === 'MANUAL' && app.gameId;
    devPanel.hidden = !manual;
    if (manual && !devPanel.firstChild) {
      devPanel.innerHTML = '<span>手動の時計</span>'
        + [100, 1000, 5000].map((ms) => '<button type="button" data-ms="' + ms + '">+' + (ms / 1000) + '秒</button>').join('');
    }
  }

  devPanel.addEventListener('click', (event) => {
    const button = event.target.closest('button[data-ms]');
    if (button) act('POST', '/advance', { ms: Number(button.dataset.ms) });
  });

  // ---- 始める ----

  window.addEventListener('resize', fitStage);
  setInterval(() => {
    if (app.screen === 'game' && app.state && app.state.clock === 'REAL') render();
  }, REDRAW_INTERVAL_MS);
  fitStage();

  // 開発やテストで使う（画面の動きには使わない）
  window.ninniku = { app };
})();
