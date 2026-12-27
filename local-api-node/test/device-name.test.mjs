import assert from 'node:assert/strict';
import test from 'node:test';
import { createRequire } from 'node:module';
import fs from 'node:fs';
import { startLocalApi } from '../src/server.mjs';
import { endpoints, validateParameters } from '../src/endpoints.mjs';

const require = createRequire(import.meta.url);
const parameters = require('../src/provider-parameters.cjs');
const token = 'nocturn_test_' + 'c'.repeat(48);
const authorization = `Bearer ${token}`;

async function fixture(t, provider) {
  const api = await startLocalApi({ token, provider });
  t.after(() => api.close());
  return { ...api, url: `http://127.0.0.1:${api.port}` };
}

function post(api, body) {
  return fetch(`${api.url}/api/deviceinfo/center/upload`, {
    method: 'POST',
    headers: { authorization, 'content-type': 'application/json' },
    body: JSON.stringify(body),
  });
}

test('deviceinfo/center/upload dispatches valid names with an account cookie and bounds input', async (t) => {
  const calls = [];
  const api = await fixture(t, async (route, params) => {
    calls.push({ route, params });
    return { body: { code: 200 } };
  });

  for (const deviceName of ['REDMI K90 · Nocturn', 'REDMI K90 with Nocturn', 'x'.repeat(60), '  K90  ']) {
    const response = await post(api, { deviceName, cookie: 'MUSIC_U=token' });
    assert.equal(response.status, 200, deviceName);
    assert.deepEqual(await response.json(), { code: 200 });
  }
  assert.deepEqual(calls.map((call) => call.route), Array(4).fill('deviceinfo/center/upload'));
  assert.equal(calls[0].params.deviceName, 'REDMI K90 · Nocturn');
  assert.equal(calls[0].params.cookie, 'MUSIC_U=token');

  for (const invalid of [
    {},
    { deviceName: 'K90' },
    { cookie: 'MUSIC_U=token' },
    { deviceName: '', cookie: 'MUSIC_U=token' },
    { deviceName: '   ', cookie: 'MUSIC_U=token' },
    { deviceName: 'K90', cookie: '   ' },
    { deviceName: 'x'.repeat(61), cookie: 'MUSIC_U=token' },
    { deviceName: 'K90\nforged', cookie: 'MUSIC_U=token' },
    { deviceName: 'K90\rforged', cookie: 'MUSIC_U=token' },
    { deviceName: 90, cookie: 'MUSIC_U=token' },
    { name: 'K90', cookie: 'MUSIC_U=token' },
    { deviceName: 'K90', cookie: 'MUSIC_U=token', os: 'android' },
  ]) {
    assert.equal(validateParameters('deviceinfo/center/upload', invalid) !== null, true, JSON.stringify(invalid));
    assert.equal((await post(api, invalid)).status, 400, JSON.stringify(invalid));
  }
  assert.equal(calls.length, 4, 'invalid requests must never reach the provider');
});

test('deviceinfo/center/upload module posts trimmed deviceName over eapi and is bundled', async () => {
  const spec = endpoints['deviceinfo/center/upload'];
  assert.equal(spec.module, 'deviceinfo_center_upload');

  const handler = require('@neteasecloudmusicapienhanced/api/module/deviceinfo_center_upload.js');
  const cookie = { MUSIC_U: 'secret-token', __csrf: 'csrf' };
  const result = await handler(
    parameters({ deviceName: '  REDMI K90 · Nocturn  ' }, cookie),
    async (url, body, options) => ({ url, body, options }),
  );
  assert.equal(result.url, '/api/deviceinfo/center/upload');
  assert.deepEqual(result.body, { deviceName: 'REDMI K90 · Nocturn' });
  assert.equal(result.options.crypto, 'eapi');

  // npm pretest rebuilds dist/main.cjs from provider.cjs; verify esbuild included the route.
  const bundle = fs.readFileSync(new URL('../dist/main.cjs', import.meta.url), 'utf8');
  assert.ok(bundle.includes('/api/deviceinfo/center/upload'), 'bundled runtime must include deviceinfo_center_upload');
});
