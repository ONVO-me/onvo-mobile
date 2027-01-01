// Runs in the page before the game. It gives the game the answers it gets in the browser player's
// frame, where most of this is refused, and keeps the ways past the app's own rules out of its reach.
(() => {
  // Adaptive Android WebGL/Canvas resolution & MSAA budget. Keeps CSS/HTML HUD sharp at native DPI
  // while preventing constrained mobile GPUs from allocating 3.0x DPR multi-million-pixel buffers.
  const maxDpr = Number('__MAX_DPR__');
  const disableWebGlAa = '__DISABLE_WEBGL_AA__' === 'true';
  if (Number.isFinite(maxDpr) && maxDpr > 0 && window.devicePixelRatio > maxDpr) {
    try {
      Object.defineProperty(window, 'devicePixelRatio', {
        get: () => maxDpr,
        configurable: true,
      });
    } catch (error) {}
  }
  const wrapContext = (proto) => {
    if (!proto || typeof proto.getContext !== 'function') return;
    const orig = proto.getContext;
    proto.getContext = function (type, attrs) {
      if (type === 'webgl2' || type === 'webgl' || type === 'experimental-webgl') {
        const next = attrs && typeof attrs === 'object' ? Object.assign({}, attrs) : {};
        if (!next.powerPreference) next.powerPreference = 'high-performance';
        if (disableWebGlAa) next.antialias = false;
        return orig.call(this, type, next);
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
