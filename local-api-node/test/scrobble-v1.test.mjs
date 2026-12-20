import assert from 'node:assert/strict';
import test from 'node:test';
import { createRequire } from 'node:module';

const require = createRequire(import.meta.url);
const createScrobbleV1 = require('../src/scrobble-v1.cjs');

function parseRecord(body) {
  const [time, action, json] = body.split('\x01');
  return { time: Number(time), action, json: JSON.parse(json) };
}

test('scrobble/v1 uploads one track (never the queue playlist) with NCBL metadata', async () => {
  const uploads = [];
  const report = createScrobbleV1({
    upload: async (_ctx, _meta, body, cookie, label) => {
      uploads.push({ record: parseRecord(body), cookie, label });
      return {
        success: true,
        fileName: `${label}.bin`,
        payload: Buffer.alloc(10),
        respBody: { code: 200 },
      };
    },
  });
  const result = await report({
    id: '347230',
    time: 120,
    total: 240,
    sourceid: '12345',
    source: 'list',
    name: '夜曲',
    artist: '周杰伦',
    bitrate: 999,
    level: 'lossless',
    fee: 1,
    vip: false,
    cookie: 'MUSIC_U=token; __csrf=csrf; Path=/; Domain=.music.163.com; HttpOnly',
  });
  assert.equal(result.status, 200);
  assert.equal(result.body.code, 200);
  assert.deepEqual(uploads.map((entry) => entry.label), ['PLV', 'PLD']);
  const [plv, pld] = uploads;
  assert.equal(plv.record.action, '_plv');
  assert.equal(pld.record.action, '_pld');
  assert.deepEqual(
    {
      id: plv.record.json.id,
      bitrate: plv.record.json.bitrate,
      bitrate_level: plv.record.json.bitrate_level,
      sourceId: plv.record.json.sourceId,
      sourcetype: plv.record.json.sourcetype,
      source: plv.record.json.source,
      fee: plv.record.json.fee,
      resource_time: plv.record.json.resource_time,
      channel: plv.record.json.channel,
    },
    {
      id: '347230',
      bitrate: 999,
      bitrate_level: 'lossless',
      sourceId: '347230',
      sourcetype: 'track',
      source: 'list',
      fee: 1,
      resource_time: 240,
      channel: 'netease',
    },
  );
  assert.equal(pld.record.json.time, 120);
  assert.equal(pld.record.json.realtime, 120);
  assert.equal(pld.record.json.resource_time, 240);
  assert.equal(pld.record.json.end, 'interrupt');
  assert.equal(pld.record.json.fee, 1);
  assert.equal(pld.record.json.sourceId, '347230');
  assert.equal(pld.record.json.sourcetype, 'track');
  assert.match(plv.cookie, /MUSIC_U=token/);
  assert.doesNotMatch(plv.cookie, /HttpOnly|Max-Age/);
});

test('scrobble/v1 falls back to track source when no queue source is available', async () => {
  let captured;
  const report = createScrobbleV1({
    upload: async (_ctx, _meta, body, _cookie, label) => {
      if (label === 'PLV') captured = parseRecord(body);
      return { success: true, fileName: 'x', payload: Buffer.alloc(1), respBody: { code: 200 } };
    },
  });
  await report({ id: '347230', time: 30, source: 'song', cookie: 'MUSIC_U=token' });
  assert.equal(captured.json.sourceId, '347230');
  assert.equal(captured.json.sourcetype, 'track');
  assert.equal(captured.json.source, 'list');
  assert.equal(captured.json.resource_time, 30);
  assert.equal(captured.json.fee, 0);
});

test('scrobble/v1 reports upload failures instead of pretending success', async () => {
  const report = createScrobbleV1({
    upload: async (_ctx, _meta, _body, _cookie, label) =>
      label === 'PLV'
        ? { success: true, fileName: 'plv', payload: Buffer.alloc(1), respBody: { code: 200 } }
        : { success: false, fileName: 'pld', payload: Buffer.alloc(1), respBody: { code: 250, data: { rate: 1 } } },
  });
  const result = await report({ id: '347230', time: 120, cookie: 'MUSIC_U=token' });
  assert.equal(result.body.code, 250);
  assert.match(result.body.msg, /PLD failed/);
  const unauthorized = await createScrobbleV1({ upload: async () => assert.fail('must not upload') })({
    id: '347230',
    time: 120,
    cookie: 'MUSIC_A=guest',
  });
  assert.equal(unauthorized.body.code, 401);
});
