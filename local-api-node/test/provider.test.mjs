import assert from 'node:assert/strict';
import test from 'node:test';
import { createRequire } from 'node:module';
import fs from 'node:fs';
import { endpoints } from '../src/endpoints.mjs';
const require = createRequire(import.meta.url);
const parameters = require('../src/provider-parameters.cjs');

test('Kotlin and Node expose the same endpoint contract', () => {
  const source = fs.readFileSync(new URL('../../local-api/src/commonMain/kotlin/dev/nocturn/localapi/client/LocalApiEndpoint.kt', import.meta.url), 'utf8');
  const kotlinPaths = [...source.matchAll(/\("([a-z0-9/_]+)"\)/g)].map((match) => match[1]);
  assert.deepEqual(kotlinPaths.sort(), Object.keys(endpoints).sort());
});

test('JSON false really cancels likes through both upstream modules', async () => {
  for (const name of ['like', 'song_like']) {
    const handler = require(`@neteasecloudmusicapienhanced/api/module/${name}.js`);
    for (const like of [true, false, 'true', 'false']) {
      const original = { id: '347230', uid: '123', like };
      const query = parameters(original, {});
      const result = await handler(query, async (_url, body) => body);
      assert.equal(result.like, String(like) === 'true', `${name}: ${like}`);
      assert.equal(original.like, like, 'caller parameters must not be mutated');
    }
  }
});

test('non-like booleans preserve their meaning in the upstream handlers', async () => {
  const recommend = require('@neteasecloudmusicapienhanced/api/module/recommend_songs.js');
  const homepage = require('@neteasecloudmusicapienhanced/api/module/homepage_block_page.js');
  for (const flag of [true, false]) {
    const daily = await recommend(parameters({ afresh: flag }, {}), async (_url, body) => body);
    const home = await homepage(parameters({ refresh: flag, cursor: 'next' }, {}), async (_url, body) => body);
    assert.equal(daily.afresh, flag);
    assert.equal(home.refresh, flag);
    assert.equal(home.cursor, 'next');
  }
});

test('unblock boolean is normalized to string for song_url_v1', () => {
  assert.equal(parameters({ unblock: true }, {}).unblock, 'true');
  assert.equal(parameters({ unblock: false }, {}).unblock, 'false');
  assert.equal(parameters({}, {}).unblock, undefined);
});

test('weblog fallback uploads the official web-player startPlay log over weapi', async () => {
  const createWebLog = require('../src/weblog.cjs');
  let captured;
  let encryptedPayload;
  const report = createWebLog({
    encrypt: (payload) => {
      encryptedPayload = payload;
      return { params: 'cipher', encSecKey: 'key' };
    },
    post: async (url, body, headers) => {
      captured = { url, body, headers };
      return { status: 200, data: { code: 200, data: { ok: true } } };
    },
  });
  const cookie = 'MUSIC_U=token; __csrf=csrf-value; Max-Age=1296000; Path=/; Domain=.music.163.com; HttpOnly';
  const result = await report('startPlay', { id: '347230', sourceid: '12345', type: 'song', cookie });
  assert.equal(
    captured.url,
    'https://clientlogusf.music.163.com/weapi/feedback/weblog?csrf_token=csrf-value',
  );
  assert.equal(captured.headers.Origin, 'https://music.163.com');
  assert.equal(captured.headers.Referer, 'https://music.163.com/');
  assert.equal(captured.headers['x-music-web-os'], 'web3');
  assert.equal(captured.headers['Content-Type'], 'application/x-www-form-urlencoded');
  assert.match(captured.headers.Cookie, /MUSIC_U=token/);
  assert.match(captured.headers.Cookie, /__csrf=csrf-value/);
  assert.doesNotMatch(captured.headers.Cookie, /Max-Age|Path=|Domain=|HttpOnly/);
  assert.deepEqual(Object.keys(encryptedPayload).sort(), ['csrf_token', 'logs']);
  assert.equal(encryptedPayload.csrf_token, 'csrf-value');
  assert.deepEqual(JSON.parse(encryptedPayload.logs), [{
    action: 'startPlay',
    json: {
      mainSite: '2',
      mainSiteWeb: '2',
      id: '347230',
      type: 'song',
      content: '',
    },
  }]);
  assert.equal(captured.body, 'params=cipher&encSecKey=key');
  assert.deepEqual(result, { status: 200, body: { code: 200, data: { ok: true } } });
});

test('weblog fallback uploads the actual played seconds as an official web-player play log', async () => {
  const createWebLog = require('../src/weblog.cjs');
  let encryptedPayload;
  let capturedUrl;
  const report = createWebLog({
    encrypt: (payload) => {
      encryptedPayload = payload;
      return { params: 'cipher' };
    },
    post: async (url) => {
      capturedUrl = url;
      return { status: 200, data: { code: 200 } };
    },
  });
  const result = await report('play', { id: '347230', time: 120, cookie: 'MUSIC_U=token; __csrf=abc' });
  assert.equal(capturedUrl, 'https://clientlogusf.music.163.com/weapi/feedback/weblog?csrf_token=abc');
  assert.deepEqual(JSON.parse(encryptedPayload.logs), [{
    action: 'play',
    json: {
      mainSite: '2',
      mainSiteWeb: '2',
      id: '347230',
      type: 'song',
      content: '',
      time: 120,
      wifi: 0,
      download: 0,
    },
  }]);
  assert.equal(result.body.code, 200);
});

test('weblog uploader keeps business failures and refuses anonymous or invalid requests', async () => {
  const createWebLog = require('../src/weblog.cjs');
  let posts = 0;
  const report = createWebLog({
    encrypt: () => ({ params: 'cipher' }),
    post: async () => {
      posts += 1;
      return { status: 200, data: { code: 250, msg: 'rate limited' } };
    },
  });
  assert.deepEqual(await report('startPlay', { id: '347230', cookie: 'MUSIC_A=guest' }), {
    status: 200,
    body: { code: 301, msg: 'An authorized account cookie is required.' },
  });
  assert.equal(posts, 0);
  assert.equal((await report('play', { id: '347230', time: 0, cookie: 'MUSIC_U=token' })).body.code, 400);
  assert.equal(posts, 0);
  assert.deepEqual(await report('play', { id: '347230', time: 120, cookie: 'MUSIC_U=token' }), {
    status: 200,
    body: { code: 250, msg: 'rate limited' },
  });
  assert.equal(posts, 1);
});

test('weblog cookie parsing accepts raw Set-Cookie attributes and values containing equals signs', () => {
  const { parseCookie } = require('../src/weblog.cjs');
  assert.deepEqual(
    parseCookie('MUSIC_U=abc==; Path=/; Domain=.music.163.com; HttpOnly; __csrf=csrf==; SameSite=Lax'),
    { MUSIC_U: 'abc==', __csrf: 'csrf==' },
  );
});

test('play/start keeps playback info on the desktop eapi log route', async () => {
  const createPlayStart = require('../src/play-start.cjs');
  let captured;
  const playStart = createPlayStart(async (url, body, option) => {
    captured = { url, body, option };
    return { body: { code: 200 } };
  });
  const result = await playStart(parameters({ id: '347230', sourceid: '12345' }, { MUSIC_U: 'token' }));
  assert.equal(captured.url, '/api/feedback/weblog');
  assert.equal(captured.option.crypto, 'eapi');
  assert.equal(captured.option.domain, 'https://clientlog.music.163.com');
  assert.equal(captured.option.cookie.MUSIC_U, 'token');
  assert.deepEqual(JSON.parse(captured.body.logs), [{
    action: 'startplay',
    json: {
      id: '347230',
      type: 'song',
      mainsite: '1',
      mainsiteWeb: '1',
      content: 'id=12345',
    },
  }]);
  assert.equal(result.body.code, 200);
});

test('play/start leaves content empty when the source list is unknown', async () => {
  const createPlayStart = require('../src/play-start.cjs');
  let captured;
  const playStart = createPlayStart(async (_url, body) => {
    captured = body;
    return { body: { code: 200 } };
  });
  await playStart(parameters({ id: '347230' }, {}));
  assert.equal(JSON.parse(captured.logs)[0].json.content, 'id=');
});

test('scrobble stays on the non-encrypted desktop primary when it succeeds', async () => {
  const createScrobbleFallback = require('../src/scrobble-fallback.cjs');
  const calls = [];
  const params = { id: '347230', sourceid: '12345', time: 120, cookie: 'MUSIC_U=token' };
  const cookie = { MUSIC_U: 'token' };
  const report = createScrobbleFallback({
    primary: async (received, receivedCookie) => {
      calls.push(['primary', received, receivedCookie]);
      return {
        status: 200,
        body: {
          code: 200,
          data: 'success',
          details: { startplay: { code: 200, data: 'success' }, play: { code: 200, data: 'success' } },
        },
      };
    },
    web: async (action) => {
      calls.push(['web', action]);
      return { status: 200, body: { code: 200 } };
    },
  });
  const result = await report(params, cookie);
  assert.equal(result.body.code, 200);
  assert.deepEqual(calls, [['primary', params, cookie]]);
});

test('scrobble falls back to web startPlay then play on primary business or detail failure', async () => {
  const createScrobbleFallback = require('../src/scrobble-fallback.cjs');
  for (const primary of [
    async () => ({ status: 200, body: { code: 301, msg: 'not logged in' } }),
    async () => ({
      status: 200,
      body: { code: 200, details: { startplay: { code: 200 }, play: { code: 250 } } },
    }),
    async () => {
      throw new Error('network failed');
    },
  ]) {
    const calls = [];
    const params = { id: '347230', sourceid: '12345', time: 120, cookie: 'MUSIC_U=token' };
    const report = createScrobbleFallback({
      primary,
      web: async (action, received) => {
        calls.push([action, received]);
        return { status: 200, body: { code: 200 } };
      },
    });
    const result = await report(params, { MUSIC_U: 'token' });
    assert.equal(result.body.code, 200);
    assert.deepEqual(calls, [['startPlay', params], ['play', params]]);
  }
});

test('scrobble web fallback stops when startPlay is rejected', async () => {
  const createScrobbleFallback = require('../src/scrobble-fallback.cjs');
  const calls = [];
  const report = createScrobbleFallback({
    primary: async () => ({ status: 200, body: { code: 250 } }),
    web: async (action) => {
      calls.push(action);
      return { status: 200, body: { code: 301, msg: 'web rejected' } };
    },
  });
  const result = await report({ id: '347230', sourceid: '12345', time: 120 }, {});
  assert.equal(result.body.code, 301);
  assert.deepEqual(calls, ['startPlay']);
});

test('zstd fallback emits a valid frame decodable by the built-in zstd decoder', async (t) => {
  const zlib = require('node:zlib');
  if (typeof zlib.zstdDecompressSync !== 'function') return t.skip('host Node has no zstd decoder');
  const compress = require('../src/zstd-fallback.cjs');
  for (const size of [0, 1, 100, 32768, 200000]) {
    const input = Buffer.alloc(size);
    for (let index = 0; index < size; index++) input[index] = index & 0xff;
    const frame = compress(input);
    assert.equal(frame.subarray(0, 4).toString('hex'), '28b52ffd');
    assert.deepEqual(zlib.zstdDecompressSync(frame), input, `round-trip size ${size}`);
  }
});

test('provider installs the zstd fallback before upstream NCBL checks for it', async (t) => {
  const zlib = require('node:zlib');
  if (typeof zlib.zstdDecompressSync !== 'function') return t.skip('host Node has no zstd decoder');
  const original = zlib.zstdCompressSync;
  try {
    zlib.zstdCompressSync = undefined;
    // Provider installation is idempotent and only fills a missing Node 18 built-in.
    require('../src/provider.cjs');
    const ncbl = require('@neteasecloudmusicapienhanced/api/util/ncbl.js');
    const codec = ncbl.getCompress();
    assert.equal(codec.name, 'zstd');
    const input = Buffer.from('ncbl zstd polyfill');
    assert.deepEqual(zlib.zstdDecompressSync(codec.compress(input)), input);
  } finally {
    zlib.zstdCompressSync = original;
  }
});

test('scrobble primary rejects missing, malformed or contradictory details envelopes', async () => {
  const createScrobbleFallback = require('../src/scrobble-fallback.cjs');
  const { primarySucceeded } = createScrobbleFallback;
  for (const bad of [
    { body: { code: 200, data: 'success' } },
    { body: { code: 200, details: {} } },
    { body: { code: 200, details: 'broken' } },
    { body: { code: 200, details: { startplay: { code: 200 } } } },
    { body: { code: 200, details: { startplay: { code: 200 }, play: { code: 301, data: 'success' } } } },
    { body: { code: 301, data: 'success', details: { startplay: { code: 200 }, play: { code: 200 } } } },
    { body: null },
  ]) {
    assert.equal(primarySucceeded(bad), false, JSON.stringify(bad));
  }

  // When primary returns an unconfirmable envelope, web fallback must run and its own code decides.
  const calls = [];
  const report = createScrobbleFallback({
    primary: async () => ({ status: 200, body: { code: 200, data: 'success', details: {} } }),
    web: async (action) => {
      calls.push(action);
      return { status: 200, body: { code: action === 'startPlay' ? 200 : 250, msg: 'rejected' } };
    },
  });
  const result = await report({ id: '347230', sourceid: '12345', time: 120 }, {});
  assert.deepEqual(calls, ['startPlay', 'play']);
  assert.equal(result.body.code, 250);
});

test('scrobble fallback normalizes malformed or throwing web responses to non-200 codes', async () => {
  const createScrobbleFallback = require('../src/scrobble-fallback.cjs');
  for (const badPlay of [undefined, null, {}, { body: null }, { body: 'bad' }, { body: {} }]) {
    const report = createScrobbleFallback({
      primary: async () => ({ status: 200, body: { code: 200, details: { startplay: { code: 200 }, play: { code: 250 } } } }),
      web: async (action) => (action === 'startPlay' ? { status: 200, body: { code: 200 } } : badPlay),
    });
    const result = await report({ id: '347230', sourceid: '12345', time: 120 }, {});
    assert.equal(typeof result.body.code, 'number');
    assert.notEqual(result.body.code, 200);
  }

  const throwingReport = createScrobbleFallback({
    primary: async () => { throw Object.assign(new Error('eapi down'), { body: { code: 502 } }); },
    web: async () => { throw Object.assign(new Error('web down'), { body: { code: 301 } }); },
  });
  const thrown = await throwingReport({ id: '347230', sourceid: '12345', time: 120 }, {});
  assert.equal(thrown.body.code, 301);

  const webOk = createScrobbleFallback({
    primary: async () => { throw new Error('eapi network error'); },
    web: async (action) => ({ status: 200, body: { code: action === 'startPlay' ? 200 : '200', data: 'success' } }),
  });
  assert.equal((await webOk({ id: '347230', sourceid: '12345' }, {})).body.code, 200);
});
