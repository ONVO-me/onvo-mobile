// Runs in the page before the game. It gives the game the answers it gets in the browser player's
// frame, where most of this is refused, and keeps the ways past the app's own rules out of its reach.
(() => {
  // Adaptive Android WebGL/Canvas rendering budget. Keeps HTML/CSS HUD native-DPI crisp and 2D
  // Canvas games at maxDpr while tightening WebGL pixel ratio, MSAA, anisotropy, and texture VRAM
  // on constrained mobile GPUs (e.g. Mali-G51/52/57, Adreno 5xx/61x, PowerVR).
  const maxDpr = Number('__MAX_DPR__');
  const maxWebGlDpr = Number('__MAX_WEBGL_DPR__');
  const disableWebGlAa = '__DISABLE_WEBGL_AA__' === 'true';
  const maxWebGlAniso = Number('__MAX_WEBGL_ANISO__');
  const maxWebGlTex = Number('__MAX_WEBGL_TEX__');

  const nativeDpr = window.devicePixelRatio || 1;
  let activeDpr = Number.isFinite(maxDpr) && maxDpr > 0 ? Math.min(nativeDpr, maxDpr) : nativeDpr;
  let activeDisableAa = disableWebGlAa;
  let activeMaxAniso = Number.isFinite(maxWebGlAniso) && maxWebGlAniso > 0 ? maxWebGlAniso : 0;
  let activeMaxTex = Number.isFinite(maxWebGlTex) && maxWebGlTex > 0 ? maxWebGlTex : 0;
  let hasWebGlContext = false;
  let inspectedGpu = false;
  const weakGpuPattern = /Mali-G5[127]|Mali-G7[12]|Mali-T|Mali-4|Adreno.* [345]\d\d|Adreno.* 6[12]\d|PowerVR|IMG|SwiftShader|llvmpipe/i;

  if (nativeDpr > 0) {
    try {
      Object.defineProperty(window, 'devicePixelRatio', {
        get: () => activeDpr,
        configurable: true,
      });
    } catch (error) {}
  }

  // Only downscale createImageBitmap once a WebGL context exists so 2D sprite sheets stay untouched.
  if (typeof window.createImageBitmap === 'function') {
    const origCreateBitmap = window.createImageBitmap.bind(window);
    window.createImageBitmap = function (...args) {
      const opts = args.length === 2 ? args[1] : args.length === 6 ? args[5] : undefined;
      const alreadyResized = opts && typeof opts === 'object' && (opts.resizeWidth || opts.resizeHeight);
      return origCreateBitmap(...args).then((bmp) => {
        const cap = activeMaxTex;
        if (!hasWebGlContext || !bmp || alreadyResized || !(cap > 0)) return bmp;
        const w = bmp.width | 0;
        const h = bmp.height | 0;
        if (w <= cap && h <= cap) return bmp;
        const scale = cap / Math.max(w, h);
        const rw = Math.max(1, Math.round(w * scale));
        const rh = Math.max(1, Math.round(h * scale));
        // Do not repeat imageOrientation: origCreateBitmap already applied flipY if requested.
        const resizeOpts = { resizeWidth: rw, resizeHeight: rh, resizeQuality: 'medium' };
        if (opts && typeof opts === 'object') {
          if (opts.premultiplyAlpha) resizeOpts.premultiplyAlpha = opts.premultiplyAlpha;
          if (opts.colorSpaceConversion) resizeOpts.colorSpaceConversion = opts.colorSpaceConversion;
        }
        return origCreateBitmap(bmp, resizeOpts)
          .then((small) => {
            try {
              bmp.close();
            } catch (error) {}
            return small;
          })
          .catch(() => bmp);
      });
    };
  }

  const patchWebGlContext = (ctx, requestedAa, forcedAaOff) => {
    if (!ctx || ctx.__onvoPatched) return ctx;
    try {
      Object.defineProperty(ctx, '__onvoPatched', { value: true });
    } catch (error) {}

    // Keep getContextAttributes().antialias aligned with what the game asked for so disabling MSAA
    // does not trigger slow full-screen copyFramebufferToTexture + software FXAA fallback passes.
    if (forcedAaOff && requestedAa && typeof ctx.getContextAttributes === 'function') {
      const origAttrs = ctx.getContextAttributes.bind(ctx);
      ctx.getContextAttributes = function () {
        const res = origAttrs();
        return res ? Object.assign({}, res, { antialias: true }) : res;
      };
    }

    if (typeof ctx.getParameter === 'function') {
      const origGetParam = ctx.getParameter.bind(ctx);
      ctx.getParameter = function (pname) {
        const val = origGetParam(pname);
        if (typeof val === 'number') {
          if (activeMaxTex > 0 && (pname === 0x0d33 || pname === 0x851c)) return Math.min(val, activeMaxTex);
          if (activeMaxAniso > 0 && pname === 0x84ff) return Math.min(val, activeMaxAniso);
        }
        return val;
      };
    }

    for (const fn of ['texParameterf', 'texParameteri']) {
      if (typeof ctx[fn] === 'function') {
        const origTexParam = ctx[fn].bind(ctx);
        ctx[fn] = function (target, pname, param) {
          if (activeMaxAniso > 0 && pname === 0x84fe && typeof param === 'number' && param > activeMaxAniso) {
            return origTexParam(target, pname, activeMaxAniso);
          }
          return origTexParam(target, pname, param);
        };
      }
    }
    return ctx;
  };

  const wrapContext = (proto) => {
    if (!proto || typeof proto.getContext !== 'function') return;
    const orig = proto.getContext;
    proto.getContext = function (type, attrs) {
      if (type === 'webgl2' || type === 'webgl' || type === 'experimental-webgl') {
        hasWebGlContext = true;
        if (Number.isFinite(maxWebGlDpr) && maxWebGlDpr > 0) {
          activeDpr = Math.min(activeDpr, maxWebGlDpr);
        }
        const next = attrs && typeof attrs === 'object' ? Object.assign({}, attrs) : {};
        const requestedAa = 'antialias' in next ? !!next.antialias : true;
        if (!next.powerPreference) next.powerPreference = 'high-performance';
        const forcedAaOff = activeDisableAa;
        if (forcedAaOff) next.antialias = false;
        const ctx = orig.call(this, type, next);
        if (ctx && !inspectedGpu) {
          inspectedGpu = true;
          try {
            const dbg = ctx.getExtension('WEBGL_debug_renderer_info');
            const renderer = dbg ? String(ctx.getParameter(dbg.UNMASKED_RENDERER_WEBGL) || '') : '';
            if (weakGpuPattern.test(renderer)) {
              activeDpr = Math.min(activeDpr, 0.75);
              activeDisableAa = true;
              activeMaxAniso = activeMaxAniso > 0 ? Math.min(activeMaxAniso, 1) : 1;
              activeMaxTex = activeMaxTex > 0 ? Math.min(activeMaxTex, 512) : 512;
            }
          } catch (error) {}
        }
        return patchWebGlContext(ctx, requestedAa, forcedAaOff);
      }
      return orig.call(this, type, attrs);
    };
  };
  try {
    wrapContext(window.HTMLCanvasElement && window.HTMLCanvasElement.prototype);
    wrapContext(window.OffscreenCanvas && window.OffscreenCanvas.prototype);
  } catch (error) {}

  // Frames of the game get a bridge from the WebView too. Only the page itself talks to the app.
  if (window !== top) delete window['__BRIDGE__'];

  // Peer connections are the one network path that neither the document policy nor the app's
  // request filter covers. The others open dialogs of the system.
  const removed = [
    [window, ['RTCPeerConnection', 'webkitRTCPeerConnection', 'RTCDataChannel', 'WebTransport', 'PaymentRequest']],
    [window, ['SpeechRecognition', 'webkitSpeechRecognition', 'PresentationRequest', 'BarcodeDetector']],
    [Navigator.prototype, ['geolocation', 'share', 'canShare', 'bluetooth', 'usb', 'serial', 'hid', 'credentials']],
    [Navigator.prototype, ['getInstalledRelatedApps', 'requestMediaKeySystemAccess', 'serviceWorker']],
  ];
  for (const [owner, names] of removed)
    for (const name of names) {
      try {
        delete owner[name];
      } catch (error) {}
    }

  const refused = [
    [window.MediaDevices, ['getUserMedia', 'getDisplayMedia', 'enumerateDevices']],
    [window.Clipboard, ['read', 'readText']],
  ];
  const refuse = () => Promise.reject(new DOMException('Not allowed in a game', 'NotAllowedError'));
  for (const [owner, names] of refused)
    for (const name of names) if (owner && name in owner.prototype) owner.prototype[name] = refuse;
  for (const name of ['getUserMedia', 'webkitGetUserMedia']) delete Navigator.prototype[name];

  // The older way to the clipboard. Bound now, so that nothing the game replaces can matter.
  const bound = (method) => Function.prototype.call.bind(method);
  const execute = bound(Document.prototype.execCommand);
  const lowercase = bound(String.prototype.toLowerCase);
  const startsWith = bound(String.prototype.startsWith);
  Document.prototype.execCommand = function (command, ...rest) {
    const name = `${command}`;
    return !startsWith(lowercase(name), 'paste') && execute(this, name, ...rest);
  };
})();
