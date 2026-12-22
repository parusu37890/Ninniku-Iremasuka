// 丼の絵を描く。docs/design/bowl.js（見本の仮の絵）の写しに、部品の画像に差し替える仕組みを足したもの（NIN-48）。
// ふだんは仮の絵（SVG）を描く。images/bowl/ に部品の画像をそろえて USE_IMAGES を true にすると、画像を重ねて描く。
// 部品の一覧、画像のファイル名と大きさ、画像生成 AI への指示文は docs/design/丼の画像.md にある。
// 使い方: <div class="bowl" data-w="74" data-yasai="MASHI" data-ninniku="FUTSU" data-abura="SUKUNAME"
//          data-karame="true" data-tamanegi="false" data-cheese="true" data-uzura="false"></div>
// data-soup="false" で空の丼になる。量は NASHI / SUKUNAME / FUTSU / MASHI / MASHIMASHI。
(function () {
  const YASAI = { SUKUNAME: [0.72, 0.4], FUTSU: [0.86, 0.7], MASHI: [1, 1], MASHIMASHI: [1.1, 1.45] };
  const AMOUNT = { SUKUNAME: 0.6, FUTSU: 0.85, MASHI: 1.1, MASHIMASHI: 1.4 };
  const DEFS = '<defs>'
    + '<linearGradient id="bwBody" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#FBF7EE"/><stop offset="1" stop-color="#D3C6AE"/></linearGradient>'
    + '<radialGradient id="bwSoupN" cx="45%" cy="35%" r="65%"><stop offset="0" stop-color="#C98A4B"/><stop offset="1" stop-color="#7C4421"/></radialGradient>'
    + '<radialGradient id="bwSoupK" cx="45%" cy="35%" r="65%"><stop offset="0" stop-color="#8F5228"/><stop offset="1" stop-color="#43200D"/></radialGradient>'
    + '<linearGradient id="bwYasai" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#F1F5D9"/><stop offset="0.55" stop-color="#D3E3A4"/><stop offset="1" stop-color="#9DBE69"/></linearGradient>'
    + '<radialGradient id="bwAbura" cx="40%" cy="35%" r="70%"><stop offset="0" stop-color="#FFF6DE"/><stop offset="1" stop-color="#E6C27A"/></radialGradient>'
    + '</defs>';
  const NOODLES = '<g fill="#F3D08F" opacity="0.75"><ellipse cx="36" cy="60" rx="3" ry="1.4"/><ellipse cx="46" cy="70" rx="2.4" ry="1.1"/><ellipse cx="122" cy="68" rx="3.2" ry="1.4"/><ellipse cx="128" cy="57" rx="2" ry="1"/><ellipse cx="60" cy="74" rx="2.6" ry="1.1"/><ellipse cx="104" cy="74" rx="2.2" ry="1"/></g>'
    + '<g fill="none" stroke-linecap="round">'
    + '<path d="M24 64 q5 -4 10 0 t10 0 t10 0 t10 0" stroke="#C9A24E" stroke-width="4"/><path d="M24 64 q5 -4 10 0 t10 0 t10 0 t10 0" stroke="#EED38A" stroke-width="2.6"/>'
    + '<path d="M96 66 q5 -4 10 0 t10 0 t10 0 t8 0" stroke="#C9A24E" stroke-width="4"/><path d="M96 66 q5 -4 10 0 t10 0 t10 0 t8 0" stroke="#EED38A" stroke-width="2.6"/>'
    + '<path d="M40 71 q6 -3 12 0 t12 0 t12 0 t12 0 t12 0 t12 0" stroke="#C9A24E" stroke-width="4"/><path d="M40 71 q6 -3 12 0 t12 0 t12 0 t12 0 t12 0 t12 0" stroke="#F2DA98" stroke-width="2.6"/>'
    + '<path d="M30 56 q6 -3 12 0 t12 0" stroke="#C9A24E" stroke-width="3.6"/><path d="M30 56 q6 -3 12 0 t12 0" stroke="#E8CB7E" stroke-width="2.2"/>'
    + '<path d="M106 55 q6 -3 12 0 t12 0" stroke="#C9A24E" stroke-width="3.6"/><path d="M106 55 q6 -3 12 0 t12 0" stroke="#E8CB7E" stroke-width="2.2"/></g>';
  const YASAI_SVG = '<path d="M32 63 C38 42 54 23 80 18 C106 23 122 42 128 63 Z" fill="url(#bwYasai)"/>'
    + '<path d="M40 60 C46 46 58 38 70 37 C62 46 56 54 54 62 Z" fill="#A9CB72" opacity="0.9"/>'
    + '<path d="M98 36 C110 42 118 50 122 61 L104 62 C104 52 102 44 98 36 Z" fill="#B7D27F" opacity="0.9"/>'
    + '<path d="M66 28 C74 24 84 24 92 28 C86 32 74 32 66 28 Z" fill="#C3DA8C"/>'
    + '<g stroke-linecap="round" fill="none"><path d="M50 52 l10 -8 M58 58 l12 -14 M70 48 l6 -12 M84 46 l-4 -14 M92 52 l-8 -16 M100 56 l-6 -12 M108 58 l-10 -10 M74 58 l4 -14 M62 40 l8 -6 M88 34 l-6 -6 M46 60 l8 -6 M114 60 l-8 -8 M80 30 l2 -8 M96 44 l6 -6" stroke="#CDBF8C" stroke-width="3.2"/>'
    + '<path d="M50 52 l10 -8 M58 58 l12 -14 M70 48 l6 -12 M84 46 l-4 -14 M92 52 l-8 -16 M100 56 l-6 -12 M108 58 l-10 -10 M74 58 l4 -14 M62 40 l8 -6 M88 34 l-6 -6 M46 60 l8 -6 M114 60 l-8 -8 M80 30 l2 -8 M96 44 l6 -6" stroke="#FBF6E2" stroke-width="1.8"/></g>'
    + '<g fill="#E9DB8E"><circle cx="60" cy="44" r="1.6"/><circle cx="76" cy="36" r="1.6"/><circle cx="84" cy="32" r="1.6"/><circle cx="92" cy="36" r="1.6"/><circle cx="70" cy="58" r="1.6"/><circle cx="98" cy="48" r="1.6"/></g>';

  // ---- 部品の画像に差し替える（NIN-48） ----

  /** true にすると、仮の絵の代わりに部品の画像を重ねて描く。画像を全部そろえてから true にする。 */
  const USE_IMAGES = false;
  /** 部品の画像の置き場所（index.html から見た場所）。 */
  const IMAGE_BASE = 'images/bowl/';

  /** 確認用のページなどから切り替えられるように、window の値があればそちらを使う。 */
  function useImages() {
    return window.BOWL_USE_IMAGES !== undefined ? !!window.BOWL_USE_IMAGES : USE_IMAGES;
  }

  /**
   * 部品の画像を1枚置く。座標は仮の絵と同じ（横 0〜160、縦 −24〜140）。
   * (x, y) は部品の基準点、w は部品の幅。高さは画像の縦横の比で決まる。
   * anchor が 'bottom' なら基準点は部品の下端の真ん中、'center' なら部品の真ん中。
   */
  function part(file, x, y, w, anchor) {
    const base = window.BOWL_IMAGE_BASE || IMAGE_BASE;
    const shift = anchor === 'bottom' ? '-100%' : '-50%';
    return '<img src="' + base + file + '" alt="" draggable="false" style="position:absolute;max-width:none;pointer-events:none;'
      + 'left:' + (x / 160 * 100).toFixed(2) + '%;top:' + ((y + 24) / 164 * 100).toFixed(2) + '%;'
      + 'width:' + (w / 160 * 100).toFixed(2) + '%;transform:translate(-50%,' + shift + ')">';
  }

  /** 部品の画像を、仮の絵と同じ順番・同じ位置で重ねる（docs/design/bowl-parts.html の重ねる順番）。 */
  function drawBowlImages(o) {
    const w = Number(o.w || 320), h = Math.round(w * 164 / 160);
    const soup = o.soup !== 'false';
    const on = (v) => v === 'true';
    const s = YASAI[o.yasai] || null;
    const peak = s ? 62 - 44 * s[1] : 60;
    let g = part('bowl.png', 80, 88, 144, 'center');
    if (soup) {
      g += part(on(o.karame) ? 'soup-karame.png' : 'soup.png', 80, 61.5, 128, 'center');
      g += part('men.png', 80, 64, 116, 'center');
      if (s) g += part('yasai-' + o.yasai.toLowerCase() + '.png', 80, 63, 96 * s[0], 'bottom');
      if (on(o.karame) && s) g += part('karame.png', 80, peak + 6, 28, 'center');
      if (on(o.cheese)) g += part('cheese.png', 64, s ? 62 - 44 * s[1] * 0.42 : 62, 30, 'center');
      if (AMOUNT[o.abura]) g += part('abura.png', 80, peak + 3, 32 * AMOUNT[o.abura], 'center');
      if (AMOUNT[o.ninniku]) g += part('ninniku.png', s ? 112 : 100, s ? 58 - 12 * s[1] : 60, 20 * AMOUNT[o.ninniku], 'center');
      if (on(o.tamanegi)) g += part('tamanegi.png', 46, 68, 18, 'center');
      if (on(o.uzura)) g += part('uzura.png', 114, 68, 26, 'center');
    }
    return '<span role="img" aria-label="' + (soup ? 'ラーメンの丼' : '空の丼') + '" style="position:relative;display:block;overflow:visible;'
      + 'width:' + w + 'px;height:' + h + 'px">' + g + '</span>';
  }

  function drawBowl(o) {
    if (useImages()) return drawBowlImages(o);
    const w = Number(o.w || 320), h = Math.round(w * 164 / 160);
    const soup = o.soup !== 'false';
    const on = (v) => v === 'true';
    const s = YASAI[o.yasai] || null;
    const peak = s ? 62 - 44 * s[1] : 60;
    let g = '<ellipse cx="80" cy="130" rx="60" ry="8" fill="#000" opacity="0.28"/>'
      + '<path d="M56 124 L60 132 L100 132 L104 124 Z" fill="#C7B89D"/>'
      + '<path d="M8 60 Q11 114 58 126 L102 126 Q149 114 152 60 Z" fill="url(#bwBody)" stroke="#B9AA8E" stroke-width="1"/>'
      + '<path d="M13 76 Q80 104 147 76" stroke="#B5341F" stroke-width="3.2" fill="none"/><path d="M17 84 Q80 110 143 84" stroke="#B5341F" stroke-width="1.2" fill="none"/>'
      + '<ellipse cx="80" cy="60" rx="72" ry="22" fill="#F8F3EA" stroke="#C4B69C" stroke-width="1"/>';
    if (!soup) {
      g += '<ellipse cx="80" cy="61.5" rx="64" ry="18" fill="#E7DDCB"/><ellipse cx="80" cy="64" rx="44" ry="10" fill="#DCD0BA"/>';
    } else {
      g += '<ellipse cx="80" cy="61.5" rx="64" ry="18" fill="' + (on(o.karame) ? 'url(#bwSoupK)' : 'url(#bwSoupN)') + '"/>' + NOODLES;
      if (s) g += '<g transform="translate(80 62) scale(' + s[0] + ' ' + s[1] + ') translate(-80 -62)">' + YASAI_SVG + '</g>';
      if (on(o.karame) && s) g += '<path transform="translate(80 ' + (peak + 2) + ')" d="M-14 6 q7 5 14 0 q7 -5 14 2" stroke="#4E230C" stroke-width="3.4" fill="none" stroke-linecap="round" opacity="0.9"/>';
      if (on(o.cheese)) g += '<g transform="translate(64 ' + (s ? 62 - 44 * s[1] * 0.42 : 62) + ')" stroke-linecap="round" fill="none"><path d="M-12 0 q4 -3 8 0 M-6 4 q4 -3 9 -1 M2 -2 q5 -3 9 1 M4 5 q4 -2 8 1 M-14 7 q4 -2 8 0" stroke="#D9A91E" stroke-width="2.8"/><path d="M-12 0 q4 -3 8 0 M-6 4 q4 -3 9 -1 M2 -2 q5 -3 9 1 M4 5 q4 -2 8 1 M-14 7 q4 -2 8 0" stroke="#F7DC5A" stroke-width="1.6"/></g>';
      if (AMOUNT[o.abura]) g += '<g transform="translate(80 ' + (peak + 3) + ') scale(' + AMOUNT[o.abura] + ')"><path d="M-15 3 C-16 -5 -6 -10 0 -8 C7 -11 17 -5 14 3 C12 8 -12 9 -15 3 Z" fill="url(#bwAbura)" stroke="#CFA866" stroke-width="0.8"/><path d="M-6 6 C-8 1 -2 -2 2 0 C6 -1 9 3 6 6 C4 8 -4 9 -6 6 Z" fill="#F8E3AE" stroke="#CFA866" stroke-width="0.6"/><ellipse cx="-5" cy="-4" rx="4" ry="1.6" fill="#FFF" opacity="0.8"/></g>';
      if (AMOUNT[o.ninniku]) g += '<g transform="translate(' + (s ? 112 : 100) + ' ' + (s ? 58 - 12 * s[1] : 60) + ') scale(' + AMOUNT[o.ninniku] + ')" fill="#F5EED3" stroke="#BFAE7C" stroke-width="0.6"><rect x="-8" y="-2" width="4" height="3.6" rx="0.8"/><rect x="-3" y="-4" width="4" height="3.6" rx="0.8"/><rect x="2" y="-2" width="4" height="3.6" rx="0.8"/><rect x="-5" y="1" width="4" height="3.6" rx="0.8"/><rect x="0" y="2" width="4" height="3.6" rx="0.8"/><rect x="5" y="2" width="3.4" height="3.2" rx="0.8"/><rect x="-10" y="3" width="3.4" height="3.2" rx="0.8"/><rect x="-1" y="-7" width="3.4" height="3.2" rx="0.8"/></g>';
      if (on(o.tamanegi)) g += '<g transform="translate(46 68)" stroke-width="0.6"><rect x="-8" y="-3" width="4.4" height="3.6" rx="0.6" fill="#FBF7FA" stroke="#B48FB3"/><rect x="-2" y="-5" width="4.4" height="3.6" rx="0.6" fill="#F4E8F2" stroke="#B48FB3"/><rect x="4" y="-2" width="4.4" height="3.6" rx="0.6" fill="#FBF7FA" stroke="#B48FB3"/><rect x="-5" y="1" width="4.4" height="3.6" rx="0.6" fill="#EEDDEB" stroke="#B48FB3"/><rect x="1" y="2" width="4.4" height="3.6" rx="0.6" fill="#FBF7FA" stroke="#B48FB3"/></g>';
      if (on(o.uzura)) g += '<g><ellipse cx="108" cy="71" rx="7" ry="5.2" fill="#F7F0E1" stroke="#CDBB98" stroke-width="0.8"/><ellipse cx="106" cy="69.4" rx="2.6" ry="1.4" fill="#FFF" opacity="0.9"/><ellipse cx="120" cy="66" rx="6.4" ry="4.8" fill="#F2E7D2" stroke="#CDBB98" stroke-width="0.8"/><ellipse cx="118" cy="64.6" rx="2.4" ry="1.3" fill="#FFF" opacity="0.9"/></g>';
    }
    return '<svg viewBox="0 -24 160 164" width="' + w + '" height="' + h + '" role="img" aria-label="' + (soup ? 'ラーメンの丼' : '空の丼') + '" style="display:block">' + DEFS + g + '</svg>';
  }

  window.drawBowl = drawBowl;
  document.querySelectorAll('.bowl').forEach(function (el) { el.innerHTML = drawBowl(el.dataset); });
})();
