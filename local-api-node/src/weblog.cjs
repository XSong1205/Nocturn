// Official web-player listening log upload.
//
// SPlayer-Next traced the logs the real web player sends and found that the legacy
// `feedback/weblog` endpoint is a cross-origin weapi request to `clientlogusf.music.163.com`
// with `mainSite/mainSiteWeb = "2"` and the exact action names `startPlay` / `play`. The
// desktop-client eapi shape (`startplay`, `mainsite = "1"`) used before was silently ignored,
// and the NCBL v1 upload is not usable from the embedded Node 18 runtime because its zstd
// frames are missing (the upstream helper falls back to gzip, which the server rejects).
const axios = require('axios').default;
const { weapi } = require('@neteasecloudmusicapienhanced/api/util/crypto.js');

const WEB_LOG_DOMAIN = 'https://clientlogusf.music.163.com';
const WEB_ORIGIN = 'https://music.163.com';
// Same browser user agent as the official web-player log request (and SPlayer-Next).
const WEB_USER_AGENT =
  'Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36 Edg/124.0.0.0';

// A login cookie returned by NetEase contains full Set-Cookie attributes. Those must not be
// replayed as cookie names when building the request header.
const COOKIE_ATTRIBUTES = new Set([
  'path',
  'domain',
  'expires',
  'max-age',
  'samesite',
  'secure',
  'httponly',
  'priority',
  'partitioned',
]);

/** Parses both a plain `k=v; k2=v2` cookie and raw concatenated Set-Cookie values. */
function parseCookie(cookie) {
  if (cookie && typeof cookie === 'object' && !Array.isArray(cookie)) return { ...cookie };
  if (typeof cookie !== 'string') return {};
  const parsed = {};
  for (const rawPart of cookie.split(';')) {
    const part = rawPart.trim();
    if (!part) continue;
    const index = part.indexOf('=');
    if (index <= 0) continue;
    const name = part.slice(0, index).trim();
    if (!name || COOKIE_ATTRIBUTES.has(name.toLowerCase())) continue;
    parsed[name] = part.slice(index + 1).trim();
  }
  return parsed;
}

/** Builds one log record with the fields captured from the official web player. */
function buildLog(action, query) {
  const id = String(query.id ?? '');
  if (!/^[1-9]\d*$/.test(id)) throw new RangeError('A positive song ID is required.');
  if (action === 'startPlay') {
    return {
      action: 'startPlay',
      json: {
        mainSite: '2',
        mainSiteWeb: '2',
        id,
        type: 'song',
        content: '',
      },
    };
  }
  if (action === 'play') {
    const time = Number(query.time);
    if (!Number.isFinite(time) || time <= 0) throw new RangeError('A positive played time is required.');
    return {
      action: 'play',
      json: {
        mainSite: '2',
        mainSiteWeb: '2',
        id,
        type: 'song',
        content: '',
        time: Math.round(time),
        wifi: 0,
        download: 0,
      },
    };
  }
  throw new RangeError('Unsupported playback log action.');
}

async function defaultPost(url, body, headers) {
  return axios.post(url, body, {
    headers,
    timeout: 12000,
    maxRedirects: 0,
    validateStatus: () => true,
  });
}

/**
 * Creates the uploader used by the provider. Dependencies are injectable so the exact wire
 * payload, headers and cookie handling can be covered without touching the music service.
 */
function createWebLog(deps = {}) {
  const post = deps.post || defaultPost;
  const encrypt = deps.encrypt || weapi;
  return async function report(action, query) {
    let log;
    try {
      log = buildLog(action, query);
    } catch (error) {
      return { status: 400, body: { code: 400, msg: error.message } };
    }
    const cookies = parseCookie(query.cookie);
    if (!cookies.MUSIC_U) {
      return { status: 200, body: { code: 301, msg: 'An authorized account cookie is required.' } };
    }
    const cookieHeader = Object.entries(cookies)
      .map(([name, value]) => `${name}=${value}`)
      .join('; ');
    const csrf = cookies.__csrf || '';
    const encrypted = encrypt({
      logs: JSON.stringify([log]),
      csrf_token: csrf,
    });
    const url = `${WEB_LOG_DOMAIN}/weapi/feedback/weblog?csrf_token=${encodeURIComponent(csrf)}`;
    const headers = {
      'Content-Type': 'application/x-www-form-urlencoded',
      'x-music-web-os': 'web3',
      Origin: WEB_ORIGIN,
      Referer: `${WEB_ORIGIN}/`,
      'User-Agent': WEB_USER_AGENT,
      Cookie: cookieHeader,
    };
    const response = await post(url, new URLSearchParams(encrypted).toString(), headers);
    const data = response?.data;
    if (!data || typeof data !== 'object' || Array.isArray(data)) {
      throw Object.assign(new Error('Invalid playback log response.'), {
        status: response?.status >= 400 ? response.status : 502,
        body: { code: response?.status >= 400 ? response.status : 502 },
      });
    }
    if (response.status >= 400) {
      throw Object.assign(new Error('Playback log request failed.'), {
        status: response.status,
        body: data,
      });
    }
    return { status: 200, body: data };
  };
}

module.exports = createWebLog;
module.exports.buildLog = buildLog;
module.exports.parseCookie = parseCookie;
module.exports.WEB_LOG_DOMAIN = WEB_LOG_DOMAIN;
