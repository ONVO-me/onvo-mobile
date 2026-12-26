function boot({ html, assets }, run) {
  const origin = 'https://game.invalid/';
  const index = origin + 'index.html';
  const mime = {
    js: 'text/javascript',
    mjs: 'text/javascript',
    css: 'text/css',
    json: 'application/json',
    wasm: 'application/wasm',
    png: 'image/png',
    jpg: 'image/jpeg',
    jpeg: 'image/jpeg',
    svg: 'image/svg+xml',
    webp: 'image/webp',
    gif: 'image/gif',
    avif: 'image/avif',
    mp3: 'audio/mpeg',
    ogg: 'audio/ogg',
    wav: 'audio/wav',
    m4a: 'audio/mp4',
    mp4: 'video/mp4',
    webm: 'video/webm',
    woff: 'font/woff',
    woff2: 'font/woff2',
    ttf: 'font/ttf',
    otf: 'font/otf',
    glb: 'model/gltf-binary',
    gltf: 'model/gltf+json',
  };
  const files = new Map();
  const urls = new Map();
  for (const { path, data } of assets) files.set(new URL(path, index).href, data);
  function local(path, base = index) {
    if (!path || /^(?:[a-z][\w+.-]*:|\/\/|#)/i.test(path)) return;
    const url = new URL(path, base);
    url.search = url.hash = '';
    if (files.has(url.href)) return url.href;
  }
  function css(text, base) {
    return text
      .replace(/@import\s+(["'])([^"']+)\1/gi, (match, _, path) =>
        local(path, base) ? '@import "' + resolve(path, base) + '"' : match,
      )
      .replace(/url\(\s*(["']?)([^"')]+)\1\s*\)/gi, (match, _, path) =>
        local(path, base) ? 'url("' + resolve(path, base) + '")' : match,
      );
  }
  // Blob modules have no directory of their own. Keep literal relative
  // imports resolvable, even for circular module graphs, via an import map.
  function moduleSource(text, base) {
    return text.replace(
      /(\b(?:from\s*|import\s*(?:\(\s*)?))(["'])(\.{0,2}\/[^'"\s]+)\2/g,
      (all, prefix, quote, src) => {
        const dep = local(src, base);
        return dep ? prefix + quote + dep + quote : all;
      },
    );
  }
  const imports = {};
  function resolve(path, base) {
    const key = local(path, base);
    if (!key) return path;
    if (!urls.has(key)) {
      const ext = key.split('.').pop().toLowerCase();
      const bytes = Uint8Array.from(atob(files.get(key)), (c) => c.charCodeAt(0));
      let content = bytes;
      urls.set(key, ''); // break cyclic references between stylesheets
      if (ext === 'css') content = css(new TextDecoder().decode(bytes), key);
      if (ext === 'js' || ext === 'mjs') content = moduleSource(new TextDecoder().decode(bytes), key);
      const url = URL.createObjectURL(new Blob([content], { type: mime[ext] || 'application/octet-stream' }));
      urls.set(key, url);
      if (ext === 'js' || ext === 'mjs') imports[key] = url;
    }
    const hash = path.indexOf('#');
    return urls.get(key) + (hash === -1 ? '' : path.slice(hash));
  }
  const doc = new DOMParser().parseFromString(html, 'text/html');
  for (const attribute of ['src', 'poster', 'href']) {
    for (const el of doc.querySelectorAll('[' + attribute + ']')) {
      if (attribute === 'href' && el.localName !== 'link') continue;
      const path = el.getAttribute(attribute);
      el.setAttribute(attribute, resolve(path));
    }
  }
  for (const el of doc.querySelectorAll('script[type="module"]:not([src])'))
    el.textContent = moduleSource(el.textContent, index);
  for (const el of doc.querySelectorAll('style')) el.textContent = css(el.textContent, index);
  for (const el of doc.querySelectorAll('[style]'))
    el.setAttribute('style', css(el.getAttribute('style'), index));
  for (const { path } of assets) if (/\.m?js$/i.test(path)) resolve(path);
  if (Object.keys(imports).length) {
    const map = doc.createElement('script');
    map.type = 'importmap';
    map.textContent = JSON.stringify({ imports }).replace(/</g, '\\u003c');
    doc.head.prepend(map);
  }

  // Handles common runtime game loaders without giving them a network origin.
  const fetchFile = window.fetch.bind(window);
  window.fetch = (input, init) => fetchFile(typeof input === 'string' ? resolve(input) : input, init);
  const open = XMLHttpRequest.prototype.open;
  XMLHttpRequest.prototype.open = function (method, url, ...args) {
    return open.call(this, method, resolve(String(url)), ...args);
  };
  for (const element of [HTMLImageElement, HTMLMediaElement, HTMLSourceElement, HTMLScriptElement]) {
    const proto = element.prototype;
    const descriptor = Object.getOwnPropertyDescriptor(proto, 'src');
    if (descriptor?.configurable && descriptor.set)
      Object.defineProperty(proto, 'src', {
        ...descriptor,
        set(value) {
          descriptor.set.call(this, resolve(String(value)));
        },
      });
  }
  let failed = false;
  window.addEventListener(
    'error',
    (event) => {
      if (event.target instanceof HTMLScriptElement || event.error) failed = true;
    },
    true,
  );
  run((root, sdk) => {
    if (failed) throw Error('Game failed to load');
    window.onvo = sdk;
    window.dispatchEvent(new CustomEvent('onvo:ready', { detail: sdk }));
    return window.OnvoGame?.mount?.(root, sdk);
  });
  // This parser-blocking bootstrap runs before the authored document.
  // Streaming the markup preserves normal script ordering and DOMContentLoaded.
  document.write(doc.documentElement.outerHTML);
}