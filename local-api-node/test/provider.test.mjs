import assert from 'node:assert/strict';
import test from 'node:test';
import { createRequire } from 'node:module';
import fs from 'node:fs';
import { endpoints } from '../src/endpoints.mjs';
const require = createRequire(import.meta.url);
const parameters = require('../src/provider-parameters.cjs');

test('Kotlin and Node expose the same endpoint contract', () => {
  const source = fs.readFileSync(new URL('../../local-api/src/commonMain/kotlin/dev/nocturn/localapi/client/LocalApiEndpoint.kt', import.meta.url), 'utf8');
  const kotlinPaths = [...source.matchAll(/\("([a-z0-9/]+)"\)/g)].map((match) => match[1]);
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

test('play/start uploads the official web-player startPlay log over weapi', async () => {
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

test('scrobble uploads the actual played seconds as an official web-player play log', async () => {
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
