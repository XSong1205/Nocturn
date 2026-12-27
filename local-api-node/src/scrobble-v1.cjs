// NCBL encrypted listening log (PLV + PLD), aligned with NeriPlayer's desktop-client
// scrobble format: stable named device identity, real fee/source/quality metadata and an
// explicit natural-end (`playend`) or interruption (`interrupt`) marker.
const {
  buildRecords,
} = require('@neteasecloudmusicapienhanced/api/util/ncbl.js');
const { parseCookie } = require('./weblog.cjs');
const createNcblUploader = require('./ncbl-client.cjs');
const { createLogContext, buildClientLogCookieHeader } = createNcblUploader;

function buildPlv(ctx, resource, source) {
  return {
    mode: 'circulation',
    download: 0,
    alg: '',
    status: 'front',
    id: String(resource.id),
    bitrate: resource.bitrate,
    type: resource.type,
    ...(resource.type === 'dj' && resource.categoryId !== undefined
      ? { categoryId: resource.categoryId }
      : {}),
    is_listentogether: 0,
    source: source.name,
    is_heart: 0,
    resource_ratio: '',
    resource_time: resource.time,
    musiceffect_id: '',
    app_mode: 2,
    bitrate_level: resource.level,
    vipType: ctx.auth.vipType,
    fee: resource.fee,
    file: 4,
    rightSource: 0,
    sourceId: source.id,
    sourcetype: source.type,
    libra_abt: '',
    channel: ctx.app.channel,
    curStartChannel: '',
  };
}

function buildPld(ctx, resource, source, played, end = 'interrupt') {
  return {
    mode: 'circulation',
    download: 0,
    alg: '',
    status: 'front',
    id: String(resource.id),
    time: played,
    type: resource.type,
    ...(resource.type === 'dj' && resource.categoryId !== undefined
      ? { categoryId: resource.categoryId }
      : {}),
    is_listentogether: 0,
    source: source.name,
    is_heart: 0,
    realtime: played,
    resource_ratio: '',
    resource_time: resource.time,
    musiceffect_id: '1001',
    app_mode: 1,
    lyriceffect: 'default',
    displayMode: 'classic',
    bitrate: resource.bitrate,
    bitrate_level: resource.level,
    vipType: ctx.auth.vipType,
    fee: resource.fee,
    file: 4,
    rightSource: 0,
    sourceId: source.id,
    sourcetype: source.type,
    end: end === 'playend' ? 'playend' : 'interrupt',
    libra_abt: '',
    channel: ctx.app.channel,
    curStartChannel: '',
  };
}

// NCBL rejects files inside the batch (e.g. dedup / rate limit) while still returning outer
// code 200 with an empty successfiles list. Never propagate a 200 code on a failed upload or
// the caller will mistake a rejected listen for a completed one.
function failureCode(respBody, fallback = 502) {
  const raw = respBody?.code;
  const code = typeof raw === 'number' ? raw
    : typeof raw === 'string' && /^-?\d+$/.test(raw.trim()) ? Number(raw.trim()) : NaN;
  return Number.isInteger(code) && code !== 200 ? code : fallback;
}

function safeDetails(value) {
  return value && typeof value === 'object' && !Array.isArray(value) ? value : null;
}

function createScrobbleV1({ upload = createNcblUploader().upload } = {}) {
  return async function scrobbleV1(query) {
    const songId = Number(query.id);
    if (!Number.isSafeInteger(songId) || songId <= 0) {
      return { status: 400, body: { code: 400, msg: 'Missing a valid song id.' } };
    }
    const playTime = Number(query.time);
    if (!Number.isFinite(playTime) || playTime <= 0) {
      return { status: 400, body: { code: 400, msg: 'Missing a valid played time.' } };
    }
    const totalTime = Number(query.total) > 0 ? Number(query.total) : playTime;
    const resourceType = query.resourceType === 'dj' ? 'dj' : 'song';
    const rawFee = Number(query.fee);
    const fee = rawFee === 1 || rawFee === 4 || rawFee === 8 ? rawFee : 0;
    const cookieObj = parseCookie(query.cookie || '');
    const ctx = createLogContext(cookieObj, query.deviceName);
    if (!ctx) {
      return { status: 401, body: { code: 401, msg: 'Missing MUSIC_U authorization.' } };
    }
    if (query.vip === true || query.vip === 'true') ctx.auth.vipType = '1';
    if (query.vip === false || query.vip === 'false') ctx.auth.vipType = '0';
    const resource = {
      id: songId,
      type: resourceType,
      categoryId: Number.isFinite(Number(query.categoryId)) ? Number(query.categoryId) : undefined,
      name: typeof query.name === 'string' ? query.name : '',
      artist: typeof query.artist === 'string' ? query.artist : '',
      bitrate: Number(query.bitrate) > 0 ? Number(query.bitrate) : 320,
      level: typeof query.level === 'string' && query.level ? query.level : 'exhigh',
      fee,
      time: totalTime,
    };
    // Documented params: sourceid = source list id (falls back to the song id when omitted),
    // source = source name (defaults to 'list'). The logged resource itself stays a single track.
    const rawSourceId = String(query.sourceid ?? '').trim();
    const source = {
      id: /^[1-9]\d*$/.test(rawSourceId) ? rawSourceId : String(songId),
      type: resourceType === 'dj' ? 'djradio' : 'track',
      name: typeof query.source === 'string' && query.source.trim() ? query.source.trim() : 'list',
    };
    const metaJson = JSON.stringify(ctx.profile);
    const cookieStr = buildClientLogCookieHeader(ctx.profile);
    const ts = Math.floor(Date.now() / 1000);
    const played = Math.min(playTime, totalTime);
    const end = query.end === 'playend' ? 'playend' : 'interrupt';
    const plvBody = buildRecords([
      { time: ts, action: '_plv', data: buildPlv(ctx, resource, source) },
    ]);
    const pldBody = buildRecords([
      { time: ts, action: '_pld', data: buildPld(ctx, resource, source, played, end) },
    ]);
    // A retry after "PLV accepted, PLD failed" must not resend PLV: the server may deduplicate
    // the already accepted file and reject the whole batch, so PLD would never be delivered.
    const plvAlreadyUploaded = query.plv_accepted === true || query.plv_accepted === 'true';
    let plvAccepted = plvAlreadyUploaded;
    try {
      let plv = null;
      if (!plvAlreadyUploaded) {
        plv = await upload(ctx, metaJson, plvBody, cookieStr, 'PLV');
        if (plv?.success !== true) {
          const rate = plv?.respBody?.data?.rate;
          return {
            status: 200,
            body: {
              code: failureCode(plv?.respBody),
              msg: `PLV upload failed${rate != null ? ` (rate=${rate})` : ''}`,
              details: safeDetails(plv?.respBody),
              plvAccepted: false,
            },
          };
        }
        plvAccepted = true;
      }
      const pld = await upload(ctx, metaJson, pldBody, cookieStr, 'PLD');
      if (pld?.success !== true) {
        return {
          status: 200,
          body: {
            code: failureCode(pld?.respBody),
            msg: 'PLV succeeded but PLD failed',
            details: {
              plv: plvAlreadyUploaded ? { skipped: true } : safeDetails(plv?.respBody),
              pld: safeDetails(pld?.respBody),
            },
            plvAccepted: true,
          },
        };
      }
      return {
        status: 200,
        body: {
          code: 200,
          data: 'scrobble_v1 上报成功',
          details: {
            plv: plvAlreadyUploaded
              ? { skipped: true }
              : { fileName: plv?.fileName || '', payloadSize: plv?.payload?.length ?? 0 },
            pld: { fileName: pld.fileName || '', payloadSize: pld.payload?.length ?? 0 },
          },
          plvAccepted: true,
        },
      };
    } catch {
      return {
        status: 502,
        body: { code: 502, msg: 'Upload exception', plvAccepted },
      };
    }
  };
}

module.exports = createScrobbleV1;
module.exports.buildPlv = buildPlv;
module.exports.buildPld = buildPld;
