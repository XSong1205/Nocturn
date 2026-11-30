import assert from 'node:assert/strict';
import test from 'node:test';
import { createRequire } from 'node:module';
import { endpoints, validateParameters } from '../src/endpoints.mjs';
const require = createRequire(import.meta.url);
const createQqSearch = require('../src/qq-search.cjs');

test('qq/search is registered and only accepts keywords', () => {
  assert.ok(Object.hasOwn(endpoints, 'qq/search'));
  assert.equal(validateParameters('qq/search', { keywords: 'Nocturne' }), null);
  for (const body of [{}, { keywords: '' }, { keywords: 'x'.repeat(201) }, { keywords: 'ok', url: 'https://evil.example' }]) {
    assert.notEqual(validateParameters('qq/search', body), null, JSON.stringify(body));
  }
});

test('qq-search queries only the legacy host with the required Referer and normalizes songs', async () => {
  const calls = [];
  const axios = {
    post: async () => { throw new Error('musicu must not be used'); },
    get: async (url, config) => {
      calls.push({ url, config });
      return { data: { data: { song: { list: [{ songmid: 'm1', songname: 'Song', singer: [{ name: 'A' }, { name: 'B' }], interval: 240 }, { songname: 'no mid' }] } } } };
    },
  };
  const result = await createQqSearch(axios)({ keywords: 'Song A', cookie: 'MUSIC_U=secret' });
  assert.equal(calls.length, 1);
  assert.equal(calls[0].url, 'https://c.y.qq.com/soso/fcgi-bin/search_for_qq_cp');
  assert.equal(calls[0].config.params.w, 'Song A');
  // The endpoint returns nothing without this Referer; no User-Agent is sent.
  assert.equal(calls[0].config.headers.Referer, 'https://y.qq.com/');
  assert.equal(calls[0].config.headers['User-Agent'], undefined);
  assert.ok(!JSON.stringify(calls).includes('secret'), 'cookie must not be forwarded');
  assert.deepEqual(result, { status: 200, body: { code: 200, songs: [{ mid: 'm1', name: 'Song', artists: ['A', 'B'], durationSec: 240 }] } });
});

test('qq-search surfaces transport failures instead of hiding them as an empty result', async () => {
  const axios = { get: async () => { throw new Error('boom'); } };
  await assert.rejects(createQqSearch(axios)({ keywords: 'none' }));
});

test('qq-search returns an empty list when the endpoint finds nothing', async () => {
  const axios = { get: async () => ({ data: { data: { song: { list: [] } } } }) };
  assert.deepEqual((await createQqSearch(axios)({ keywords: 'none' })).body, { code: 200, songs: [] });
});
