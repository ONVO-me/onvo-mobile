function run(mount) {
  window.addEventListener('message', function init(event) {
    if (event.source !== parent || event.data !== 'onvo:init' || !event.ports[0]) return;
    window.removeEventListener('message', init);
    const channel = event.ports[0];
    const pending = new Map();
    const connections = new Set();
    let view,
      storageMode,
      handlers,
      seq = 0;
    function command(type, payload) {
      return new Promise((resolve, reject) => {
        const id = ++seq;
        const timer = setTimeout(() => {
          pending.delete(id);
          reject(Object.assign(new Error('timeout'), { code: 'timeout' }));
        }, type === 'instance' ? 65000 : 8500);
        pending.set(id, (error, result) => {
          clearTimeout(timer);
          pending.delete(id);
          if (error) reject(Object.assign(new Error(error), { code: error }));
          else resolve(result);
        });
        try {
          channel.postMessage({ id, type, payload, session: view.session, version: view.version });
        } catch {
          pending.get(id)('validation_failed');
        }
      });
    }
    // Defer reads initiated inside mount until its ready message is queued.
    const request = (op, key, value, revision) =>
      Promise.resolve().then(() => command('storage', { op, key, value, revision }));
    const listeners = new Set();
    let players = [],
      player,
      rosterKey;
    // The host resolves the final display text. A sandbox never gets a profile
    // object, account ID, auth token or the account behind a hidden seat.
    function playerView(next) {
      const row = (id) => {
        const identity = next.identities?.[id] ?? (next.online ? 'guest' : 'solo');
        const name = next.names[id];
        const gender = identity === 'public' && next.genders?.[id];
        return Object.freeze({
          id,
          identity,
          isSignedIn: identity === 'public' || (identity === 'solo' && next.soloProfile === true),
          isHost: id === next.host,
          country: next.countries?.[id] ?? null,
          ...(gender === 'male' || gender === 'female' ? { gender } : {}),
          name,
          displayName: name,
          connected: next.connected && next.players.includes(id),
        });
      };
      const key = JSON.stringify([
        next.session,
        next.self,
        next.host,
        next.seats,
        next.players,
        next.identities,
        next.soloProfile,
        next.names,
        next.countries,
        next.genders,
        next.connected,
      ]);
      if (key === rosterKey) return;
      rosterKey = key;
      players = Object.freeze(next.seats.map(row));
      player = players.find((p) => p.id === next.self) ?? row(next.self);
      for (const listener of listeners) listener(players);
    }
    // Send only the age of the last trusted input to the host. Include the
    // trailing input in a burst without increasing the 10s reporting cadence.
    let lastReport = -Infinity, lastInput, inputTimer;
    function reportInput() {
      inputTimer = undefined;
      lastReport = performance.now();
      channel.postMessage({ type: 'input', ageMs: lastReport - lastInput });
    }
    function input(event) {
      if (!event.isTrusted) return;
      lastInput = performance.now();
      const wait = 10000 - (lastInput - lastReport);
      if (wait <= 0) {
        clearTimeout(inputTimer);
        reportInput();
      } else inputTimer ??= setTimeout(reportInput, wait);
    }
    for (const event of ['pointermove','pointerdown','keydown','wheel'])
      window.addEventListener(event,input,{capture:true,passive:true});
    const game = {
      sponsors: {
        list: () => Promise.resolve().then(()=>command('placement',{action:'list'})),
        visible: (id) => command('placement',{action:'visible',id}),
        open: (id) => command('placement',{action:'open',id}),
      },
      get player() {
        return player;
      },
      get players() {
        return players;
      },
      onConnectionChanged(fn) {
        connections.add(fn);
        return () => connections.delete(fn);
      },
      onPlayersChanged(fn) {
        listeners.add(fn);
        return () => listeners.delete(fn);
      },
      ui: {
        openProfile(seat) {
          channel.postMessage({ type: 'profile', session: view.session, seat });
        },
      },
      storage: {
        get mode() {
          return storageMode;
        },
        list: () => request('list'),
        get: (key) => request('get', key),
        set: (key, value, revision) => request('set', key, value, revision),
        delete: (key, revision) => request('delete', key, undefined, revision),
      },
      roomData(collection) {
        const session = view.session,
          groupScope = view.groupScope;
        const request = (op, key, value, revision) =>
          Promise.resolve().then(() => {
            if (session !== view.session)
              throw Object.assign(Error('session_changed'), { code: 'session_changed' });
            return command('storage', { scope: 'room', groupScope, collection, op, key, value, revision });
          });
        return {
          list: () => request('list'),
          get: (key) => request('get', key),
          set: (key, value, revision) => request('set', key, value, revision),
          delete: (key, revision) => request('delete', key, undefined, revision),
        };
      },
      shared: {
        list: () => request('sharedList'),
        get: (key) => request('sharedGet', key),
      },
      get snapshot() {
        return view;
      },
      openChat() {
        channel.postMessage({ type: 'chat', session: view.session });
      },
      openRoom() {
        channel.postMessage({ type: 'room', session: view.session });
      },
      // The game specifies only domain data. ONVO handles delivery and ownership.
      positions: (positions) => {
        if (view.online && view.connected && view.voiceRange)
          channel.postMessage({ type: 'positions', session: view.session, positions });
      },
      sync(name, data, to) {
        if (
          !view.online ||
          !view.connected ||
          view.rulesOnly ||
          (to && (!view.groupScope || to !== '@group')) ||
          typeof name !== 'string' ||
          !/^[a-zA-Z][a-zA-Z0-9_.:-]{0,58}$/.test(name)
        )
          return false;
        channel.postMessage({
          type: 'sync',
          name,
          session: view.session,
          payload: data,
          to,
          groupScope: view.groupScope,
        });
        return true;
      },
      signal: (data, to) => {
        if (
          !view.online ||
          !view.connected ||
          view.rulesOnly ||
          (to && (!view.groupScope || to !== '@group'))
        )
          return false;
        channel.postMessage({
          type: 'signal',
          session: view.session,
          payload: data,
          to,
          groupScope: view.groupScope,
        });
        return true;
      },
      emit: (data, to) => command('event', { data, to, groupScope: view.groupScope }),
      save: (data) => command('save', data),
    };
    channel.onmessage = ({ data }) => {
      if (data.type === 'ack') pending.get(data.id)?.(data.error, data.result);
      if (data.type === 'sync' && data.session === view?.session)
        handlers?.sync?.(data.from, data.name, data.payload);
      if (data.type === 'signal') handlers?.signal?.(data.from, data.payload);
      if (data.type === 'data' && data.session === view?.session) handlers?.roomDataChanged?.(data.payload);
      if (data.type === 'event') handlers?.event?.(data.from, data.payload);
      if (data.type === 'viewport') handlers?.viewport?.(data.payload);
      if (data.type === 'focus') handlers?.focus?.(data.active);
      if (data.type === 'sound') handlers?.sound?.(data.enabled);
      if (data.type === 'look') handlers?.look?.(data.x, data.y);
      if (data.type === 'graphics') handlers?.graphics?.(data.settings);
      if (data.type === 'view') {
        const old = view;
        view = data.payload;
        playerView(view);
        storageMode = data.storageMode;
        if (!handlers) {
          try {
            if (data.instance) {
              let role = data.instance.role;
              const call = (action, input) => Promise.resolve().then(() => command('instance', { action, input }));
              game.instance = Object.freeze({
                get role() { return role; },
                preview: !!data.instance.preview,
                read: () => call('read'),
                async create(input) {
                  const value = await call('create', input);
                  role = value.role;
                  return value;
                },
                submit: (data, answers) => call('submit', { data, answers }),
                results: before => call('results', before),
              });
            }
            if (data.milestones === true) {
              const kinds = ['level.start', 'level.complete', 'level.fail', 'objective.complete', 'tutorial.complete'];
              const sent = new Set();
              game.milestone = (kind, milestone) => {
                if (sent.size >= 32 || !kinds.includes(kind) ||
                    !Number.isInteger(milestone) || milestone < 1 || milestone > 1024) return;
                const key = kind + milestone;
                if (sent.has(key)) return;
                sent.add(key);
                const session = view.session;
                // A game can report its first level inside mount. Queue after
                // ready without creating an acknowledgement or timeout.
                queueMicrotask(() => {
                  try { channel.postMessage({ type: 'milestone', session, kind, milestone }); } catch {}
                });
              };
            }
            handlers = mount(document.body, game) || {};
            const graphics =
              typeof handlers.graphics === 'function' && Array.isArray(handlers.graphicsOptions)
                ? handlers.graphicsOptions
                    .slice(0, 8)
                    .filter((key) => typeof key === 'string' && key.length < 24)
                : [];
            channel.postMessage({ type: 'ready', hasLook: typeof handlers.look === 'function', graphics });
          } catch (error) {
            console.error(error);
            channel.postMessage({ type: 'failure' });
          }
        } else {
          if (old.connection !== view.connection || old.hostReturnAt !== view.hostReturnAt)
            for (const listener of connections) listener(view);
          handlers.change?.(old);
        }
      }
    };
  });
}