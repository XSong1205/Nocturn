import test from 'node:test';
import assert from 'node:assert/strict';
import { personalFmModes, personalFmScenes, validateParameters } from '../src/endpoints.mjs';

test('private FM mode accepts every documented mode and requires a scene only for scene mode', () => {
  for (const mode of personalFmModes) {
    const body = { mode, cookie: 'MUSIC_U=token' };
    if (mode === 'SCENE_RCMD') body.submode = 'FOCUS';
    assert.equal(validateParameters('personal/fm/mode', body), null);
  }
  assert.match(validateParameters('personal/fm/mode', { mode: 'SCENE_RCMD', cookie: 'x' }), /submode/);
  assert.match(validateParameters('personal/fm/mode', { mode: 'DEFAULT', submode: 'FOCUS', cookie: 'x' }), /SCENE_RCMD/);
  assert.match(validateParameters('personal/fm/mode', { mode: 'DEFAULT' }), /cookie/);
});

test('private FM mode rejects unknown modes, scenes and transport or batch options', () => {
  for (const bad of [
    { mode: 'default', cookie: 'x' },
    { mode: 'SCENE_RCMD', submode: 'UNKNOWN', cookie: 'x' },
    { mode: 'DEFAULT', cookie: 'x', limit: 5 },
    { mode: 'DEFAULT', cookie: 'x', timestamp: 1 },
  ]) assert.notEqual(validateParameters('personal/fm/mode', bad), null);
});

test('private FM trash requires an account and a positive string-transported id', () => {
  assert.equal(validateParameters('fm_trash', { id: '9007199254740993', cookie: 'x' }), null);
  for (const bad of [
    { id: '9007199254740993' },
    { id: '0', cookie: 'x' },
    { id: '', cookie: 'x' },
    { id: '1', cookie: 'x', time: 50 },
    { id: '1', cookie: 'x', alg: 'RT' },
  ]) assert.notEqual(validateParameters('fm_trash', bad), null);
});
