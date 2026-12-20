// NCBL encrypted listening log (PLV + PLD), modelled after SPlayer-Next's playback log
// payloads: real fee, source id/type and the actual played time are carried so other clients
// (including cross-device resume) can understand the report.
const {
  buildRecords,
  extractContext,
  buildCookieStr,
  buildMetaJson,
  doUpload,
} = require('@neteasecloudmusicapienhanced/api/util/ncbl.js');
const { parseCookie } = require('./weblog.cjs');

function toNcblSourceType(resourceType, sourceType) {
  if (resourceType === 'dj') return 'djradio';
  if (sourceType === 'song') return 'track';
  if (sourceType === 'radio') return 'djradio';
  return sourceType || 'song';
}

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

function buildPld(ctx, resource, source, played) {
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
    end: 'interrupt',
    libra_abt: '',
    channel: ctx.app.channel,
    curStartChannel: '',
  };
}

function createScrobbleV1({ upload = doUpload } = {}) {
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
    const sourceId = String(query.sourceid || query.sourceId || songId);
    const resourceType = query.resourceType === 'dj' ? 'dj' : 'song';
    const sourceType = typeof query.source === 'string' ? query.source : 'song';
    const ncblSourceType = toNcblSourceType(resourceType, sourceType);
    const rawFee = Number(query.fee);
    const fee = rawFee === 1 || rawFee === 4 || rawFee === 8 ? rawFee : 0;
    const cookieObj = parseCookie(query.cookie || '');
    cookieObj.os = 'pc';
    const ctx = extractContext(cookieObj);
    if (!ctx.auth.token) {
      return { status: 401, body: { code: 401, msg: 'Missing MUSIC_U authorization.' } };
    }
    const resource = {
      id: songId,
      type: resourceType,
      categoryId: Number.isFinite(Number(query.categoryId)) ? Number(query.categoryId) : undefined,
      name: typeof query.name === 'string' ? query.name : '',
      artist: typeof query.artist === 'string' ? query.artist : '',
      bitrate: Number(query.bitrate) > 0 ? Number(query.bitrate) : 320,
      level: typeof query.level === 'string' ? query.level : 'exhigh',
      fee,
      time: totalTime,
    };
    const source = {
      id: sourceId,
      type: ncblSourceType,
      name: ncblSourceType,
    };
    const metaJson = buildMetaJson(ctx);
    const cookieStr = buildCookieStr(ctx);
    const ts = Math.floor(Date.now() / 1000);
    const played = Math.min(playTime, totalTime);
    const plvBody = buildRecords([
      { time: ts, action: '_plv', data: buildPlv(ctx, resource, source) },
    ]);
    const pldBody = buildRecords([
      { time: ts, action: '_pld', data: buildPld(ctx, resource, source, played) },
    ]);
    try {
      const plv = await upload(ctx, metaJson, plvBody, cookieStr, 'PLV');
      if (!plv.success) {
        const rate = plv.respBody?.data?.rate;
        return {
          status: 200,
          body: {
            code: plv.respBody?.code || 502,
            msg: `PLV upload failed${rate != null ? ` (rate=${rate})` : ''}`,
            details: plv.respBody,
          },
        };
      }
      const pld = await upload(ctx, metaJson, pldBody, cookieStr, 'PLD');
      if (!pld.success) {
        return {
          status: 200,
          body: {
            code: pld.respBody?.code || 502,
            msg: 'PLV succeeded but PLD failed',
            details: { plv: plv.respBody, pld: pld.respBody },
          },
        };
      }
      return {
        status: 200,
        body: {
          code: 200,
          data: 'scrobble_v1 上报成功',
          details: {
            plv: { fileName: plv.fileName, payloadSize: plv.payload.length },
            pld: { fileName: pld.fileName, payloadSize: pld.payload.length },
          },
        },
      };
    } catch (error) {
      return {
        status: 502,
        body: { code: 502, msg: `Upload exception: ${error?.message || error}` },
      };
    }
  };
}

module.exports = createScrobbleV1;
module.exports.buildPlv = buildPlv;
module.exports.buildPld = buildPld;
module.exports.toNcblSourceType = toNcblSourceType;
