// Runs before the game, in the same page. Everything it uses later is looked up now, and nothing
// of it keeps a name, so the game can not reach it. It owns the app's end of the game's message port.
//
// To the app go `c` for connected, `a` for a batch that was taken, and `m0` or `m1` with a message
// of the game, where 1 means that a touch came right before it.
(() => {
  const bridge = window['__BRIDGE__'];
  delete window['__BRIDGE__'];
  if (!bridge) return;
  const native = bridge.postMessage.bind(bridge);
  const { stringify, parse } = JSON;
  const now = performance.now.bind(performance);
  const { isArray, from } = Array;
  const { getPrototypeOf, values } = Object;
  const { isFinite, isSafeInteger } = Number;

  // The largest honest message is a document of 128 KiB, counted as JSON, with a few fields around it.
  const longest = 256 * 1024;
  const perSecond = 400;
  // The app takes every message on its main thread.
  const lengthPerSecond = 4 * 1024 * 1024;
  const touchLasts = 2000;
  let post,
    count = 0,
    length = 0,
    since = 0,
    touched = -Infinity;

  // Events that the game makes up are not trusted.
  for (const type of ['pointerup', 'touchend', 'keydown']) {
    const touch = (event) => event.isTrusted && (touched = now());
    addEventListener(type, touch, { capture: true, passive: true });
  }

  // The photo and file picker, also inside a shadow tree. The app refuses it as well.
  addEventListener('click', (event) => event.composedPath()[0].type === 'file' && event.preventDefault(), true);

  // JSON would silently turn NaN into null and drop undefined. Storage refuses both.
  function isStorable(value, depth = 0) {
    if (depth > 32) return false;
    if (value === null || typeof value === 'boolean' || typeof value === 'string') return true;
    if (typeof value === 'number') return isFinite(value);
    if (typeof value !== 'object') return false;
    // `from` also visits the holes of an array.
    if (isArray(value)) return from(value).every((item) => isStorable(item, depth + 1));
    const kind = getPrototypeOf(value);
    return (kind === null || kind === Object.prototype) && values(value).every((item) => isStorable(item, depth + 1));
  }

  function refuse(message, error) {
    if (message && isSafeInteger(message.id)) post({ type: 'ack', id: message.id, error });
  }

  function receive({ data }) {
    const time = now();
    if (time - since >= 1000) {
      since = time;
      count = length = 0;
    }
    if (++count > perSecond) return refuse(data, 'rate_limit');
    const type = data ? data.type : undefined;
    const isStorage = type === 'storage';
    if (isStorage && data.payload && data.payload.op === 'set' && !isStorable(data.payload.value))
      return refuse(data, 'validation_failed');
    let text;
    try {
      text = stringify(data);
    } catch (error) {
      return refuse(data, 'validation_failed');
    }
    if (typeof text !== 'string') return;
    if (text.length > longest) return refuse(data, isStorage ? 'validation_failed' : 'too_large');
    length += text.length;
    if (length > lengthPerSecond) return refuse(data, 'rate_limit');
    native((time - touched < touchLasts ? 'm1' : 'm0') + text);
    // One touch opens one panel, so a closed one does not come right back.
    if (type === 'room' || type === 'chat' || type === 'profile') touched = -Infinity;
  }

  // JSON.parse, unlike a literal, keeps a "__proto__" key from another player as plain data.
  function push(batch) {
    try {
      for (const message of parse(batch)) post(message);
    } finally {
      native('a');
    }
  }
  // An old WebView has no channel for this and runs a script instead.
  if (bridge.addEventListener) bridge.addEventListener('message', (event) => push(event.data));
  else window['__BRIDGE__push'] = push;

  addEventListener('load', function connect(event) {
    // The page can send events of this name too.
    if (!event.isTrusted) return;
    removeEventListener('load', connect);
    const channel = new MessageChannel();
    post = channel.port1.postMessage.bind(channel.port1);
    channel.port1.onmessage = receive;
    postMessage('onvo:init', '*', [channel.port2]);
    native('c');
  });

  // Touches belong to the game. The rules come first and weigh as little as possible, so any rule
  // of the game wins.
  const style = document.createElement('style');
  style.textContent = `
    html {
      -webkit-user-select: none;
      user-select: none;
      -webkit-tap-highlight-color: transparent;
      touch-action: pan-x pan-y;
      overscroll-behavior: none;
    }
    a, img { -webkit-user-drag: none; }
    input, textarea, [contenteditable] { -webkit-user-select: text; user-select: text; }
  `;
  if (window.CSSStyleSheet && 'adoptedStyleSheets' in document && window.CSS && CSS.supports('selector(:where(a))')) {
    const sheet = new CSSStyleSheet();
    sheet.replaceSync(style.textContent.replace(/^( {4})([^ }].*) \{/gm, '$1:where($2) {'));
    document.adoptedStyleSheets = [sheet];
  } else document.head.append(style);
})();
