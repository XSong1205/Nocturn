import assert from 'node:assert/strict';
import test from 'node:test';
import { createRequire } from 'node:module';

const require = createRequire(import.meta.url);
const createScrobbleV1 = require('../src/scrobble-v1.cjs');
const { deriveDeviceId } = require('../src/ncbl-client.cjs');

function parseRecord(body) {
  const [time, action, json] = body.split('\x01');
  return { time: Number(time), action, json: JSON.parse(json) };
}

test('scrobble/v1 uploads one track record with NCBL metadata and documented source params', async () => {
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
      sourceId: '12345',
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
  assert.equal(pld.record.json.sourceId, '12345');
  assert.equal(pld.record.json.sourcetype, 'track');
  assert.match(plv.cookie, /MUSIC_U=token/);
  assert.doesNotMatch(plv.cookie, /HttpOnly|Max-Age/);
});

test('scrobble/v1 falls back to track id and documented list source defaults when omitted', async () => {
  const captured = [];
  const report = createScrobbleV1({
    upload: async (_ctx, _meta, body, _cookie, label) => {
      captured.push(parseRecord(body));
      return { success: true, fileName: 'x', payload: Buffer.alloc(1), respBody: { code: 200 } };
    },
  });
  await report({ id: '347230', time: 30, cookie: 'MUSIC_U=token' });
  assert.equal(captured.length, 2);
  for (const entry of captured) {
    assert.equal(entry.json.id, '347230');
    assert.equal(entry.json.sourceId, '347230');
    assert.equal(entry.json.sourcetype, 'track');
    assert.equal(entry.json.source, 'list');
    assert.equal(entry.json.resource_time, 30);
    assert.equal(entry.json.fee, 0);
  }
});

test('scrobble/v1 honors explicit source name and defaults omitted source to list', async () => {
  let captured;
  const report = createScrobbleV1({
    upload: async (_ctx, _meta, body, _cookie, label) => {
      if (label === 'PLV') captured = parseRecord(body).json;
      return { success: true, fileName: 'x', payload: Buffer.alloc(1), respBody: { code: 200 } };
    },
  });
  await report({ id: '347230', time: 30, sourceid: '12345', source: 'song', cookie: 'MUSIC_U=token' });
  assert.equal(captured.id, '347230');
  assert.equal(captured.sourceId, '12345');
  assert.equal(captured.source, 'song');
  // Clamps played time to total and caps played time at total duration.
  const times = [];
  await createScrobbleV1({
    upload: async (_ctx, _meta, body, _cookie, label) => {
      if (label === 'PLD') times.push(parseRecord(body).json.time);
      return { success: true, fileName: 'x', respBody: { code: 200, data: { successfiles: ['x'] } } };
    },
  })({ id: '347230', time: 500, total: 240, cookie: 'MUSIC_U=token' });
  assert.deepEqual(times, [240]);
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

test('scrobble/v1 never returns code 200 when server accepts HTTP/batch but rejects our file', async () => {
  const okPlv = { success: true, fileName: 'plv', payload: Buffer.alloc(1), respBody: { code: 200, data: { successfiles: ['plv'] } } };
  const reportPlvRejected = createScrobbleV1({
    upload: async (_ctx, _meta, _body, _cookie, label) =>
      label === 'PLV'
        ? { success: false, fileName: 'plv', payload: Buffer.alloc(1), respBody: { code: 200, data: { successfiles: [], rate: 0, xinfo: 'dedup' }, message: '' } }
        : okPlv,
  });
  const plvResult = await reportPlvRejected({ id: '347230', time: 120, cookie: 'MUSIC_U=token' });
  assert.notEqual(plvResult.body.code, 200);
  assert.equal(plvResult.body.code, 502);
  assert.equal(plvResult.body.plvAccepted, false);
  assert.match(plvResult.body.msg, /PLV upload failed.*rate=0/);

  const reportPldRejected = createScrobbleV1({
    upload: async (_ctx, _meta, _body, _cookie, label) =>
      label === 'PLV'
        ? okPlv
        : { success: false, fileName: 'pld', payload: Buffer.alloc(1), respBody: { code: 200, data: { successfiles: [] } } },
  });
  const pldResult = await reportPldRejected({ id: '347230', time: 120, cookie: 'MUSIC_U=token' });
  assert.notEqual(pldResult.body.code, 200);
  assert.equal(pldResult.body.code, 502);
  assert.equal(pldResult.body.plvAccepted, true);
  assert.match(pldResult.body.msg, /PLD failed/);
});

test('scrobble/v1 retry after PLV acceptance skips PLV and sends only the missing PLD', async () => {
  const labels = [];
  const report = createScrobbleV1({
    upload: async (_ctx, _meta, _body, _cookie, label) => {
      labels.push(label);
      return {
        success: true,
        fileName: `${label}.bin`,
        payload: Buffer.alloc(4),
        respBody: { code: 200, data: { successfiles: [`${label}.bin`] } },
      };
    },
  });
  const result = await report({
    id: '347230',
    time: 120,
    plv_accepted: true,
    cookie: 'MUSIC_U=token',
  });
  assert.equal(result.body.code, 200);
  assert.equal(result.body.plvAccepted, true);
  assert.deepEqual(labels, ['PLD']);
});

test('scrobble/v1 handles abnormal uploader results and network exceptions without throwing', async () => {
  for (const bad of [undefined, null, {}, 'bad', { success: 'true' }]) {
    const report = createScrobbleV1({ upload: async () => bad });
    const result = await report({ id: '347230', time: 10, cookie: 'MUSIC_U=token' });
    assert.equal(result.body.code, 502, `unexpected success for ${JSON.stringify(bad)}`);
  }
  const throwing = createScrobbleV1({
    upload: async () => { throw new Error('TLS failed https://clientlog3.music.163.com?MUSIC_U=secret'); },
  });
  const thrown = await throwing({ id: '347230', time: 10, cookie: 'MUSIC_U=token' });
  assert.equal(thrown.body.code, 502);
  assert.doesNotMatch(thrown.body.msg, /MUSIC_U|clientlog3/);

  const noPayload = createScrobbleV1({
    upload: async () => ({ success: true }),
  });
  const ok = await noPayload({ id: '347230', time: 10, cookie: 'MUSIC_U=token' });
  assert.equal(ok.body.code, 200);
  assert.equal(ok.body.details.pld.payloadSize, 0);

  const badParams = await reportBadParams();
  async function reportBadParams() {
    const r = createScrobbleV1({ upload: async () => assert.fail('invalid params must not upload') });
    return [await r({ id: '0', time: 10 }), await r({ id: '347230', time: 0 })];
  }
  assert.deepEqual(badParams.map((item) => item.body.code), [400, 400]);
});

test('scrobble/v1 uses playend, a stable named device id and matching NCBL metadata', async () => {
  const captured = [];
  const report = createScrobbleV1({
    upload: async (ctx, metaJson, body, cookie) => {
      captured.push({ ctx, meta: JSON.parse(metaJson), record: parseRecord(body), cookie });
      return { success: true, fileName: 'x', payload: Buffer.alloc(1), respBody: { code: 200 } };
    },
  });
  const result = await report({
    id: '347230',
    time: 120,
    total: 240,
    end: 'playend',
    deviceName: '  REDMI K90 · Nocturn  ',
    cookie: 'MUSIC_U=token; __csrf=csrf; Path=/; HttpOnly',
  });
  assert.equal(result.body.code, 200);
  const [plv, pld] = captured;
  assert.equal(pld.record.action, '_pld');
  assert.equal(pld.record.json.end, 'playend');
  assert.equal(plv.ctx.deviceName, 'REDMI K90 · Nocturn');
  assert.equal(plv.ctx.profile.mode, 'REDMI K90 · Nocturn');
  assert.equal(plv.ctx.profile.deviceId, deriveDeviceId('token', 'REDMI K90 · Nocturn'));
  assert.equal(plv.meta.deviceId, plv.ctx.profile.deviceId);
  assert.equal(plv.meta.mode, 'REDMI K90 · Nocturn');
  assert.match(plv.cookie, /deviceId=[0-9A-F]{32}/);
  assert.match(plv.cookie, /mode=REDMI%20K90%20%C2%B7%20Nocturn/);
  // The second upload must reuse the same account/device identity, not a fresh random id.
  assert.equal(plv.meta.deviceId, pld.meta.deviceId);
});
