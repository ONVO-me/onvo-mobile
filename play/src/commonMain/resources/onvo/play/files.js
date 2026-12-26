// Runs in the page before a website game whose files lie on the device. The addresses in the
// game work as they are, so this only does the three things that `boot` of the browser player
// does besides: offer the SDK, notice a broken start, and show the game's own document.
function start(run) {
  const request = new XMLHttpRequest();
  request.open('GET', 'index.html', false);
  request.send();
  const doc = new DOMParser().parseFromString(request.responseText, 'text/html');

  // The sandbox makes the game's own files foreign to it. Asked for with `crossorigin` they
  // are not: pictures can become textures, sounds can be mixed, and errors keep their text.
  for (const element of doc.querySelectorAll('img, audio, video, script[src], link'))
    if (!element.hasAttribute('crossorigin')) element.setAttribute('crossorigin', 'anonymous');
  for (const { prototype } of [HTMLImageElement, HTMLMediaElement, HTMLScriptElement]) {
    const { set, ...src } = Object.getOwnPropertyDescriptor(prototype, 'src');
    Object.defineProperty(prototype, 'src', {
      ...src,
      set(value) {
        if (!this.hasAttribute('crossorigin')) this.crossOrigin = 'anonymous';
        set.call(this, value);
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
  // The parser is still inside this script, so the game's scripts keep their order.
  document.write(doc.documentElement.outerHTML);
}
