// NCBL encrypted client-log uploader for listening history.
//
// The wire format follows NeriPlayer's NeteaseScrobbleRequest / NeteaseScrobbleUploader:
// a stable per-account device id derived from the MUSIC_U session, a readable device name
// registered through eapi, and separate `_plv` / `_pld` NCBL batches. The upstream helper in
// @neteasecloudmusicapienhanced/api is still used for the NCBL container itself, but its
// desktop fallbacks (random device id, missing device name) are deliberately not used here.
const crypto = require('node:crypto');
const axios = require('axios').default;
const {
  encryptNCBL,
  buildMultipart,
} = require('@neteasecloudmusicapienhanced/api/util/ncbl.js');
const { eapi } = require('@neteasecloudmusicapienhanced/api/util/crypto.js');
const { parseCookie } = require('./weblog.cjs');

const CLIENT_LOG_UPLOAD_URL =
  'https://clientlog3.music.163.com/api/clientlog/encrypt/upload?multiupload=true';
const DEVICE_NAME_URL = 'https://interfacepc.music.163.com/eapi/deviceinfo/center/upload';
const DESKTOP_APP_VERSION = '3.1.35';
const DESKTOP_VERSION_CODE = '205293';
const DESKTOP_OS_VERSION = 'Microsoft-Windows-10-Professional-build-19045-64bit';
const CLIENT_LOG_USER_AGENT =
  'Mozilla/5.0 (Windows NT 10.0; WOW64) AppleWebKit/537.36 (KHTML, like Gecko) Safari/537.36 ' +
  `Chrome/91.0.4472.164 NeteaseMusicDesktop/${DESKTOP_APP_VERSION}`;
const CLIENT_LOG_REFERER = 'https://music.163.com/di';
const DEVICE_ID_SALT = 'neriplayer-scrobble-device:';
const DEFAULT_DEVICE_NAME = 'Nocturn';
const MAX_DEVICE_NAME_LENGTH = 32;
const DEVICE_NAME_RETRY_MS = 60 * 60 * 1000;

function sanitizeDeviceName(raw) {
  const printable = String(raw ?? '').replace(/[\u0000-\u001f\u007f-\u009f]/g, '').trim();
  if (!printable) return DEFAULT_DEVICE_NAME;
  const characters = Array.from(printable);
  if (characters.length <= MAX_DEVICE_NAME_LENGTH) return printable;
  return characters.slice(0, MAX_DEVICE_NAME_LENGTH).join('').trimEnd() || DEFAULT_DEVICE_NAME;
}

function deriveDeviceId(musicU, deviceName) {
  return crypto
    .createHash('sha256')
    .update(`${DEVICE_ID_SALT}${deviceName}\u0000${musicU}`, 'utf8')
    .digest('hex')
    .slice(0, 32)
    .toUpperCase();
}

function encodeCookiePart(value) {
  return encodeURIComponent(String(value ?? ''));
}

function isRawCookieChar(value) {
  return /^[!-~]+$/.test(value) && !value.includes(';');
}

function buildClientLogCookieHeader(profile) {
  const entries = [...Object.entries(profile), ['__remember_me', 'true']];
  return entries
    .map(([name, value]) => `${name}=${isRawCookieChar(String(value ?? '')) ? value : encodeCookiePart(value)}`)
    .join('; ');
}

function buildEncodedCookieHeader(header) {
  return Object.entries(header)
    .map(([name, value]) => `${encodeCookiePart(name)}=${encodeCookiePart(value)}`)
    .join('; ');
}

/**
 * Builds the exact desktop cookie/meta profile shared by the NCBL ciphertext and HTTP Cookie
 * header. Only session cookies come from the login; device fields are derived here once.
 */
function createLogContext(rawCookie, rawDeviceName, nowMs = Date.now()) {
  const cookies = parseCookie(rawCookie);
  const musicU = cookies.MUSIC_U || '';
  if (!musicU) return null;
  const deviceName = sanitizeDeviceName(rawDeviceName);
  const deviceId = deriveDeviceId(musicU, deviceName);
  const wnmcId = cookies.WNMCID || `${deviceId.slice(0, 6).toLowerCase()}.${nowMs}.01.0`;
  const profile = {
    'JSESSIONID-WYYY': cookies['JSESSIONID-WYYY'] || '',
    MUSIC_U: musicU,
    NMTID: cookies.NMTID || '',
    WEVNSM: '1.0.0',
    WNMCID: wnmcId,
    __csrf: cookies.__csrf || '',
    _iuqxldmzr_: '33',
    _ntes_nnid: cookies._ntes_nnid || ',',
    _ntes_nuid: cookies._ntes_nuid || '',
    appver: `${DESKTOP_APP_VERSION}.${DESKTOP_VERSION_CODE}`,
    channel: 'netease',
    clientSign: '',
    deviceId,
    mode: deviceName,
    ntes_kaola_ad: '1',
    os: 'pc',
    osver: DESKTOP_OS_VERSION,
  };
  return {
    profile,
    cookies,
    deviceId,
    deviceName,
    csrf: cookies.__csrf || '',
    app: {
      channel: 'netease',
      version: DESKTOP_APP_VERSION,
      versionCode: DESKTOP_VERSION_CODE,
    },
    auth: {
      token: musicU,
      vipType: cookies.vipType || '',
    },
  };
}

function buildDeviceNameHeader(ctx, nowMs) {
  const requestSuffix = crypto.randomInt(0, 10000);
  return {
    osver: DESKTOP_OS_VERSION,
    deviceId: ctx.deviceId,
    os: 'pc',
    appver: `${DESKTOP_APP_VERSION}.${DESKTOP_VERSION_CODE}`,
    versioncode: '140',
    mobilename: ctx.deviceName,
    buildver: String(Math.floor(nowMs / 1000)),
    resolution: '1920x1080',
    __csrf: ctx.csrf,
    channel: 'netease',
    requestId: `${nowMs}_${String(requestSuffix).padStart(4, '0')}`,
    MUSIC_U: ctx.auth.token,
  };
}

function parseResponseBody(data) {
  if (data && typeof data === 'object' && !Buffer.isBuffer(data)) return data;
  if (typeof data !== 'string' || !data) return null;
  try {
    return JSON.parse(data);
  } catch {
    return null;
  }
}

async function defaultPost(url, data, options) {
  return axios.post(url, data, options);
}

function createNcblUploader(deps = {}) {
  const post = deps.post || defaultPost;
  const clock = deps.clock || Date.now;
  const encrypt = deps.encrypt || encryptNCBL;
  const multipart = deps.multipart || buildMultipart;
  const nameCrypto = deps.eapi || eapi;
  let namedDeviceId = null;
  let failedDeviceId = null;
  let failedAtMs = 0;

  function shouldNameDevice(deviceId, nowMs) {
    if (namedDeviceId === deviceId) return false;
    const sinceFailure = nowMs - failedAtMs;
    return failedDeviceId !== deviceId || sinceFailure < 0 || sinceFailure >= DEVICE_NAME_RETRY_MS;
  }

  function recordDeviceNaming(deviceId, named, nowMs) {
    if (named) {
      namedDeviceId = deviceId;
      failedDeviceId = null;
    } else {
      failedDeviceId = deviceId;
      failedAtMs = nowMs;
    }
  }

  async function requestDeviceName(ctx, nowMs) {
    const header = buildDeviceNameHeader(ctx, nowMs);
    const payload = { deviceName: ctx.deviceName, header, e_r: false };
    const encrypted = nameCrypto('/api/deviceinfo/center/upload', payload);
    const response = await post(DEVICE_NAME_URL, new URLSearchParams(encrypted).toString(), {
      headers: {
        'Content-Type': 'application/x-www-form-urlencoded',
        'User-Agent': CLIENT_LOG_USER_AGENT,
        Cookie: buildEncodedCookieHeader(header),
      },
      timeout: 12000,
      maxRedirects: 0,
      validateStatus: () => true,
    });
    if (response?.status >= 400) return false;
    const body = parseResponseBody(response?.data);
    return Number(body?.code) === 200;
  }

  async function nameDeviceIfNeeded(ctx) {
    const startedAtMs = clock();
    if (!shouldNameDevice(ctx.deviceId, startedAtMs)) return;
    let named = false;
    try {
      named = await requestDeviceName(ctx, startedAtMs);
    } catch {
      named = false;
    }
    // Naming is cosmetic for the playback record; failure must never block the scrobble.
    recordDeviceNaming(ctx.deviceId, named, clock());
  }

  async function uploadRecord(ctx, metaJson, record) {
    const payload = encrypt(
      Buffer.isBuffer(metaJson) ? metaJson : Buffer.from(metaJson, 'utf8'),
      Buffer.from(record, 'utf8'),
    );
    const { boundary, fileName, multipartBody } = multipart(payload);
    const response = await post(CLIENT_LOG_UPLOAD_URL, multipartBody, {
      headers: {
        'Content-Type': `multipart/form-data; boundary=${boundary}`,
        'Content-Length': multipartBody.length,
        'User-Agent': CLIENT_LOG_USER_AGENT,
        Referer: CLIENT_LOG_REFERER,
        Cookie: buildClientLogCookieHeader(ctx.profile),
      },
      timeout: 15000,
      maxRedirects: 0,
      maxBodyLength: 10 * 1024 * 1024,
      validateStatus: () => true,
    });
    const body = parseResponseBody(response?.data);
    const accepted =
      Number(body?.code) === 200 &&
      Array.isArray(body?.data?.successfiles) &&
      body.data.successfiles.includes(fileName);
    return {
      success: accepted,
      fileName,
      payload,
      respBody: body || { code: response?.status >= 400 ? response.status : 502 },
    };
  }

  async function upload(ctx, metaJson, body, _cookieStr, _label) {
    await nameDeviceIfNeeded(ctx);
    return uploadRecord(ctx, metaJson, body);
  }

  return { upload };
}

module.exports = createNcblUploader;
module.exports.createNcblUploader = createNcblUploader;
module.exports.createLogContext = createLogContext;
module.exports.sanitizeDeviceName = sanitizeDeviceName;
module.exports.deriveDeviceId = deriveDeviceId;
module.exports.buildClientLogCookieHeader = buildClientLogCookieHeader;
module.exports.buildDeviceNameHeader = buildDeviceNameHeader;
module.exports.parseResponseBody = parseResponseBody;
module.exports.DEFAULT_DEVICE_NAME = DEFAULT_DEVICE_NAME;
