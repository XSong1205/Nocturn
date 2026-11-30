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

test('qq-search uses the fixed musicu host and normalizes songs', async () => {
  const calls = [];
  const axios = {
    post: async (url, body) => {
      calls.push(url);
      return { data: { req: { data: { body: { song: { list: [{ mid: 'm1', name: 'Song', singer: [{ name: 'A' }, { name: 'B' }], interval: 240 }, { name: 'no mid' }] } } } } } };
    },
    get: async () => { throw new Error('legacy must not be used when musicu has results'); },
  };
  const result = await createQqSearch(axios)({ keywords: 'Song A', cookie: 'MUSIC_U=secret' });
  assert.deepEqual(calls, ['https://u.y.qq.com/cgi-bin/musicu.fcg']);
  assert.deepEqual(result, { status: 200, body: { code: 200, songs: [{ mid: 'm1', name: 'Song', artists: ['A', 'B'], durationSec: 240 }] } });
});

test('qq-search falls back to the legacy endpoint when musicu is empty or fails', async () => {
  let legacyUrl;
  const axios = {
    post: async () => { throw new Error('boom'); },
    get: async (url) => { legacyUrl = url; return { data: { data: { song: { list: [{ songmid: 'm2', songname: 'Old', singer: [{ name: 'C' }], interval: 100 }] } } } }; },
  };
  const result = await createQqSearch(axios)({ keywords: 'Old' });
  assert.equal(legacyUrl, 'https://c.y.qq.com/soso/fcgi-bin/search_for_qq_cp');
  assert.equal(result.body.songs[0].mid, 'm2');
});

test('qq-search surfaces failure when both endpoints fail', async () => {
  const axios = { post: async () => { throw new Error('x'); }, get: async () => { throw new Error('y'); } };
  await assert.rejects(createQqSearch(axios)({ keywords: 'none' }));
});

test('qq-search returns an empty list when musicu is empty and legacy is empty', async () => {
  const axios = {
    post: async () => ({ data: { req: { data: { body: { song: { list: [] } } } } } }),
    get: async () => ({ data: { data: { song: { list: [] } } } }),
  };
  assert.deepEqual((await createQqSearch(axios)({ keywords: 'none' })).body, { code: 200, songs: [] });
});
