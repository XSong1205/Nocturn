import assert from 'node:assert/strict';
import test from 'node:test';
import { createRequire } from 'node:module';
import { endpoints, validateParameters } from '../src/endpoints.mjs';
const require = createRequire(import.meta.url);
const createQqQrc = require('../src/qq-qrc.cjs');

test('qq/lyric/qrc is a registered endpoint that requires a safe songmid', () => {
  assert.ok(Object.hasOwn(endpoints, 'qq/lyric/qrc'));
  assert.equal(validateParameters('qq/lyric/qrc', { songmid: '001abcDEF123' }), null);
  for (const body of [{}, { songmid: '' }, { songmid: 'a/b' }, { songmid: 'x'.repeat(33) }, { songmid: 123 }, { songmid: 'ok', extra: 1 }]) {
    assert.notEqual(validateParameters('qq/lyric/qrc', body), null, JSON.stringify(body));
  }
});

test('qq-qrc posts to the fixed QQ host and returns raw ciphertext without a cookie', async () => {
  let call;
  const axios = { post: async (url, body, config) => { call = { url, body, config }; return { data: { req: { data: { qrc: 1, lyric: 'AABB', trans: 'CCDD', roma: 'EEFF' } } } }; } };
  const result = await createQqQrc(axios)({ songmid: 'mid123', cookie: 'MUSIC_U=secret' });
  assert.equal(call.url, 'https://u.y.qq.com/cgi-bin/musicu.fcg');
  assert.equal(call.body.req.param.songMID, 'mid123');
  assert.equal(call.config.maxRedirects, 0);
  assert.equal(call.body.req.param.roma, 1, 'romanization must be requested');
  assert.ok(!JSON.stringify(call).includes('secret'), 'cookie must not be forwarded');
  assert.deepEqual(result, { status: 200, body: { code: 200, qrc: true, lyric: 'AABB', trans: 'CCDD', roma: 'EEFF' } });
});

test('qq-qrc reports 404 business code when upstream has no lyric data', async () => {
  const axios = { post: async () => ({ data: { req: {} } }) };
  const result = await createQqQrc(axios)({ songmid: 'mid123' });
  assert.deepEqual(result.body, { code: 404, qrc: false, lyric: '', trans: '', roma: '' });
});

test('qq-qrc coerces non-string lyric fields to empty strings', async () => {
  const axios = { post: async () => ({ data: { req: { data: { qrc: 0, lyric: 5, trans: null, roma: 7 } } } }) };
  const result = await createQqQrc(axios)({ songmid: 'mid123' });
  assert.deepEqual(result.body, { code: 200, qrc: false, lyric: '', trans: '', roma: '' });
});
