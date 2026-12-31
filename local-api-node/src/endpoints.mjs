// Explicit routes are also the only provider modules included in the mobile bundle.
// Request transport controls are intentionally absent from the parameter lists.
export const endpoints = Object.freeze({
  'login/qr/key': { module: 'login_qr_key', params: ['cookie'] },
  'login/qr/create': { module: 'login_qr_create', params: ['key', 'qrimg', 'cookie'], required: ['key'] },
  'login/qr/check': { module: 'login_qr_check', params: ['key'], required: ['key'] },
  'login/status': { module: 'login_status', params: [] },
  'login/refresh': { module: 'login_refresh', params: [] },
  'register/anonimous': { module: 'register_anonimous', params: [], keys: 'xeapi' },
  'captcha/sent': { module: 'captcha_sent', params: ['phone', 'ctcode'], required: ['phone'] },
  'captcha/sent/v1': { module: 'captcha_sent_v1', params: ['phone', 'ctcode'], required: ['phone'] },
  'captcha/verify': { module: 'captcha_verify', params: ['phone', 'captcha', 'ctcode'], required: ['phone', 'captcha'] },
  'login/cellphone': { module: 'login_cellphone', params: ['phone', 'captcha', 'password', 'countrycode'], required: ['phone'] },
  logout: { module: 'logout', params: [] },
  'deviceinfo/center/upload': { module: 'deviceinfo_center_upload', params: ['deviceName'], required: ['deviceName', 'cookie'] },
  search: { module: 'search', params: ['keywords', 'type', 'limit', 'offset'], required: ['keywords'] },
  cloudsearch: { module: 'cloudsearch', params: ['keywords', 'type', 'limit', 'offset'], required: ['keywords'] },
  'search/suggest': { module: 'search_suggest', params: ['keywords', 'type'], required: ['keywords'] },
  'search/default': { module: 'search_default', params: [] },
  'search/hot/detail': { module: 'search_hot_detail', params: [] },
  'song/detail': { module: 'song_detail', params: ['ids'], required: ['ids'] },
  'song/url/v1': { module: 'song_url_v1', params: ['id', 'level', 'immerseType', 'unblock'], required: ['id', 'level'], keys: 'xeapi', batchId: true },
  'check/music': { module: 'check_music', params: ['id', 'br'], required: ['id'] },
  'song/music/detail': { module: 'song_music_detail', params: ['id'], required: ['id'] },
  lyric: { module: 'lyric', params: ['id'], required: ['id'] },
  'lyric/new': { module: 'lyric_new', params: ['id'], required: ['id'] },
  personalized: { module: 'personalized', params: ['limit'] },
  'personalized/newsong': { module: 'personalized_newsong', params: ['limit'] },
  'recommend/resource': { module: 'recommend_resource', params: [], required: ['cookie'] },
  'recommend/songs': { module: 'recommend_songs', params: ['afresh'] },
  'homepage/block/page': { module: 'homepage_block_page', params: ['refresh', 'cursor'] },
  banner: { module: 'banner', params: ['type'] },
  toplist: { module: 'toplist', params: [] },
  'toplist/detail': { module: 'toplist_detail', params: [] },
  'playlist/catlist': { module: 'playlist_catlist', params: [] },
  'playlist/hot': { module: 'playlist_hot', params: [] },
  'playlist/highquality/tags': { module: 'playlist_highquality_tags', params: [] },
  'top/playlist': { module: 'top_playlist', params: ['cat', 'order', 'limit', 'offset'] },
  'top/playlist/highquality': { module: 'top_playlist_highquality', params: ['cat', 'limit', 'before'] },
  'playlist/detail': { module: 'playlist_detail', params: ['id', 's'], required: ['id'] },
  'playlist/track/all': { module: 'playlist_track_all', params: ['id', 'limit', 'offset'], required: ['id'] },
  'playlist/subscribe': { module: 'playlist_subscribe', params: ['id', 't'], required: ['id', 't'] },
  'playlist/create': { module: 'playlist_create', params: ['name', 'privacy', 'type'], required: ['name', 'cookie'] },
  'playlist/delete': { module: 'playlist_delete', params: ['id'], required: ['id', 'cookie'], batchId: true },
  'playlist/tracks': { module: 'playlist_tracks', params: ['pid', 'tracks', 'op'], required: ['pid', 'tracks', 'op', 'cookie'] },
  'song/order/update': { module: 'song_order_update', params: ['pid', 'ids'], required: ['pid', 'ids', 'cookie'] },
  'playlist/name/update': { module: 'playlist_name_update', params: ['id', 'name'], required: ['id', 'name', 'cookie'] },
  'playlist/desc/update': { module: 'playlist_desc_update', params: ['id', 'desc'], required: ['id', 'desc', 'cookie'], allowEmpty: ['desc'] },
  'playlist/tags/update': { module: 'playlist_tags_update', params: ['id', 'tags'], required: ['id', 'tags', 'cookie'], allowEmpty: ['tags'] },
  'user/detail': { module: 'user_detail', params: ['uid'], required: ['uid'] },
  'vip/info/v2': { module: 'vip_info_v2', params: [], required: ['cookie'] },
  'user/account': { module: 'user_account', params: [] },
  'user/subcount': { module: 'user_subcount', params: [] },
  'user/level': { module: 'user_level', params: [] },
  'listen/data/total': { module: 'listen_data_total', params: [] },
  'playmode/intelligence/list': { module: 'playmode_intelligence_list', params: ['id', 'pid', 'sid', 'count'], required: ['id', 'pid'] },
  'user/playlist': { module: 'user_playlist', params: ['uid', 'limit', 'offset'], required: ['uid'] },
  'user/playlist/create': { module: 'user_playlist_create', params: ['uid', 'limit', 'offset'], required: ['uid'] },
  'user/playlist/collect': { module: 'user_playlist_collect', params: ['uid', 'limit', 'offset'], required: ['uid'] },
  'record/recent/song': { module: 'record_recent_song', params: ['limit'] },
  likelist: { module: 'likelist', params: ['uid'], required: ['uid'] },
  like: { module: 'like', params: ['id', 'like'], required: ['id'] },
  'song/like': { module: 'song_like', params: ['id', 'uid', 'like'], required: ['id', 'uid', 'like'] },
  album: { module: 'album', params: ['id'], required: ['id'] },
  'album/sub': { module: 'album_sub', params: ['id', 't'], required: ['id', 't', 'cookie'] },
  'album/sublist': { module: 'album_sublist', params: ['limit', 'offset'], required: ['cookie'] },
  artists: { module: 'artists', params: ['id'], required: ['id'] },
  'artist/detail': { module: 'artist_detail', params: ['id'], required: ['id'] },
  'artist/follow/count': { module: 'artist_follow_count', params: ['id'], required: ['id'] },
  'artist/album': { module: 'artist_album', params: ['id', 'limit', 'offset'], required: ['id'] },
  'artist/songs': { module: 'artist_songs', params: ['id', 'order', 'limit', 'offset'], required: ['id'] },
  'artist/sub': { module: 'artist_sub', params: ['id', 't'], required: ['id', 't', 'cookie'] },
  'artist/sublist': { module: 'artist_sublist', params: ['limit', 'offset'], required: ['cookie'] },
  'personal/fm': { module: 'personal_fm', params: [] },
  'personal/fm/mode': {
    module: 'personal_fm_mode',
    params: ['mode', 'submode'],
    required: ['mode', 'cookie'],
  },
  // Explicitly removing a song from private FM; the local adapter defaults the module's alg/time.
  'fm_trash': { module: 'fm_trash', params: ['id'], required: ['id', 'cookie'] },
  'ad/listening/rights': { module: 'ad_listening_rights', params: [], keys: 'xeapi' },
  'ad/listening/rights/gain': { module: 'ad_listening_rights_gain', params: ['reqUid', 'uid', 'rightsGainMethod', 'type_ids', 'creativeType', 'exposureTime', 'clickTime'], keys: 'xeapi' },
  'ad/get': { module: 'ad_get', params: ['type_ids'], keys: 'xeapi' },
  'register/checktoken/v3': { module: 'register_checktoken_v3', params: ['refresh'] },
  // NCBL encrypted PLV + PLD upload, handled by ./scrobble-v1.cjs. `end` separates a natural
  // playend from an interrupt; `deviceName` becomes the named desktop device in the log profile.
  'scrobble/v1': { module: null, params: ['id', 'time', 'total', 'sourceid', 'source', 'name', 'artist', 'bitrate', 'level', 'vip', 'fee', 'end', 'deviceName', 'plv_accepted'], required: ['id', 'time'] },
  // Non-encrypted desktop scrobble: id + sourceid are required, time is optional. The provider
  // falls back to the official web-player logs only when this primary upload fails.
  scrobble: { module: 'scrobble', params: ['id', 'sourceid', 'time'], required: ['id', 'sourceid'] },
  // Non-upstream route: desktop `startplay` entry handled by ./play-start.cjs for 最近播放.
  'play/start': { module: null, params: ['id', 'sourceid', 'type'], required: ['id'] },
  'relay/play/state/submit': { module: 'relay_play_state_submit', params: ['id', 'sessionId', 'progress', 'playMode', 'type'], required: ['id'] },
  'top/song': { module: 'top_song', params: ['type'] },
  // Non-upstream source: QQ Music QRC lyrics (handled by ./qq-qrc.cjs, returns raw ciphertext).
  'qq/lyric/qrc': { module: null, params: ['songmid'], required: ['songmid'] },
  // Non-upstream source: QQ Music song search, only used to resolve a songmid (handled by ./qq-search.cjs).
  'qq/search': { module: null, params: ['keywords'], required: ['keywords'] },
});

export const audioQualities = Object.freeze([
  'standard', 'exhigh', 'lossless', 'hires',
  'jyeffect', 'dolby', 'vivid', 'jymaster', 'sky'
]);
export const immerseTypes = Object.freeze(['c512', 'ste2', 'aac2', 'c51', 'ste', 'aac']);
export const personalFmModes = Object.freeze([
  'DEFAULT', 'FAMILIAR', 'EXPLORE', 'SCENE_RCMD', 'PUZZLE_MODE_RCMD',
]);
export const personalFmScenes = Object.freeze([
  'EXERCISE', 'FOCUS', 'NIGHT_EMO', 'SLEEP_HELP', 'RELAX', 'CHEERFUL', 'LYRICAL', 'CURE',
  'SWEET', 'RHYTHM_BLUES', 'RAINY', 'GAMES', 'RAP', 'K_POP', 'ORIGINAL_MUSICIAL',
  'ELECTRONIC', 'COMMUTE', 'TAKE_SHOWER', 'COFFEE_SHOP', 'ROCK', 'INSPIRATIONAL', 'CHINESE',
  'ENGLISH', 'YUEYU', 'MANYAO', 'JINGDIAN', 'LIGHT', 'GUOFENG', 'FOLK', 'ACG', 'GUDIAN',
  'JAZZ', 'JAPANESE', 'GLOBAL', 'FRANCH', 'BLUE', 'DANCE', 'LATIN', 'PUNK', 'COUNTRY',
  'MUSICAL', 'YINGSHI',
]);
const levels = new Set(audioQualities);
const immerseTypeSet = new Set(immerseTypes);
const personalFmModeSet = new Set(personalFmModes);
const personalFmSceneSet = new Set(personalFmScenes);
const idFields = new Set(['id', 'uid', 'pid', 'sid']);
const countFields = new Set(['limit', 'offset', 's', 'count']);
const positiveId = /^[1-9]\d{0,19}$/;
const searchTypes = new Set(['1', '10', '100', '1000', '1002', '1004', '1006', '1009', '1014', '1018', '2000']);

function validIds(value, batch = false) {
  if (typeof value === 'number') return Number.isSafeInteger(value) && value > 0;
  if (typeof value !== 'string') return false;
  const ids = value.split(',');
  return ids.length <= (batch ? 200 : 1) && ids.every((id) => positiveId.test(id));
}

function validOrderIds(value) {
  if (typeof value !== 'string') return false;
  let ids;
  if (value.startsWith('[')) {
    if (!value.endsWith(']')) return false;
    const inner = value.slice(1, -1).trim();
    if (!inner) return false;
    ids = [];
    let rest = inner;
    while (rest.length) {
      const match = /^\s*(?:"([0-9]+)"|([0-9]+))\s*(,|$)/.exec(rest);
      if (!match) return false;
      ids.push(match[1] ?? match[2]);
      rest = rest.slice(match[0].length);
    }
  } else {
    ids = value.split(',');
  }
  return ids.length >= 1 && ids.length <= 2000 &&
    ids.every((id) => positiveId.test(id)) &&
    new Set(ids).size === ids.length;
}

export function validateParameters(endpoint, body) {
  const spec = Object.hasOwn(endpoints, endpoint) ? endpoints[endpoint] : null;
  if (!spec) return 'Unknown endpoint.';
  if (!body || Array.isArray(body) || typeof body !== 'object') return 'Expected a JSON object.';
  const allowed = new Set([...spec.params, 'cookie']);
  for (const [key, value] of Object.entries(body)) {
    if (!allowed.has(key)) return `Unsupported parameter: ${key}.`;
    if (!['string', 'number', 'boolean'].includes(typeof value)) return `Invalid parameter: ${key}.`;
    if (typeof value === 'number' && !Number.isFinite(value)) return `Invalid parameter: ${key}.`;
    const maxLength = key === 'cookie' ? 16384 : key === 'ids' && endpoint === 'song/order/update' ? 40000 : ['ids', 'tracks'].includes(key) || (key === 'id' && spec.batchId) ? 4200 : 4096;
    if (typeof value === 'string' && value.length > maxLength) return `Parameter too long: ${key}.`;
    if (key === 'cookie' && typeof value !== 'string') return 'cookie must be a string.';
    if (key === 'cookie' && /[\r\n\0]/.test(value)) return 'Invalid cookie.';
    if (key === 'cookie' && spec.required?.includes('cookie') && !value.trim()) return 'An account cookie is required.';
    if (idFields.has(key) && !validIds(value, key === 'id' && spec.batchId)) return `Invalid parameter: ${key}.`;
    if (key === 'ids' && endpoint === 'song/order/update') {
      if (!validOrderIds(value)) return 'ids must contain 1–2000 unique comma-separated positive song IDs.';
    } else if (key === 'ids' && (typeof value !== 'string' || !validIds(value, true))) {
      return 'ids must be a string containing at most 200 comma-separated positive IDs.';
    }
    if (key === 'tracks' && (typeof value !== 'string' || !validIds(value, true))) return 'tracks must contain at most 200 comma-separated positive IDs.';
    if (countFields.has(key) && (!/^\d+$/.test(String(value)) || Number(value) > (key === 'offset' ? 100000 : 200))) return `Invalid parameter: ${key}.`;
    if (key === 'limit' && Number(value) < 1) return 'limit must be positive.';
    if (key === 'keywords' && (typeof value !== 'string' || value.trim().length < 1 || value.length > 200)) return 'keywords must contain 1–200 characters.';
    if (key === 'key' && (typeof value !== 'string' || !/^[A-Za-z0-9_-]{1,256}$/.test(value))) return 'Invalid QR key.';
    if (key === 'songmid' && (typeof value !== 'string' || !/^[A-Za-z0-9]{1,32}$/.test(value))) return 'Invalid songmid.';
    if (key === 'level' && !levels.has(value)) return 'Unsupported audio quality.';
    if (key === 'immerseType' && !immerseTypeSet.has(value)) return 'Unsupported immerse type.';
    if (key === 'mode' && !personalFmModeSet.has(value)) return 'Unsupported private FM mode.';
    if (key === 'submode' && !personalFmSceneSet.has(value)) return 'Unsupported private FM scene.';
    if (key === 'unblock' && ![true, false, 'true', 'false'].includes(value)) return 'unblock must be boolean.';
    if (key === 't' && !['1', '2'].includes(String(value))) return 't must be 1 or 2.';
    if (['name', 'cat'].includes(key)) {
      const maxLen = endpoint === 'scrobble/v1' ? 200 : 40;
      if (typeof value !== 'string' || !value.trim() || value.length > maxLen) return `${key} must contain 1–${maxLen} characters.`;
    }
    if (key === 'desc' && (typeof value !== 'string' || value.length > 1000)) return 'desc must contain at most 1000 characters.';
    if (key === 'tags' && (typeof value !== 'string' || (value !== '' && (value.split(';').length > 3 || value.split(';').some((tag) => !tag.trim() || tag.length > 40))))) return 'tags must be empty or contain 1–3 labels of at most 40 characters.';
    if (key === 'privacy' && !['0', '10'].includes(String(value))) return 'privacy must be 0 or 10.';
    if (key === 'op' && !['add', 'del'].includes(value)) return 'op must be add or del.';
    if (key === 'order' && !(endpoint === 'artist/songs' ? ['hot', 'time'] : ['hot', 'new']).includes(value)) return 'Unsupported order.';
    if (key === 'before' && (!/^\d+$/.test(String(value)) || !Number.isSafeInteger(Number(value)))) return 'before must be a nonnegative safe integer timestamp.';
    if (key === 'like' && ![true, false, 'true', 'false'].includes(value)) return 'like must be boolean.';
    if (['qrimg', 'afresh', 'refresh'].includes(key) && typeof value !== 'boolean') return `${key} must be boolean.`;
    if (key === 'type') {
      const accepted = endpoint === 'search/suggest' ? ['mobile', 'web'].includes(value)
        : endpoint === 'banner' ? ['0', '1', '2', '3'].includes(String(value))
        : endpoint === 'playlist/create' ? ['NORMAL', 'VIDEO', 'SHARED'].includes(value)
        : endpoint === 'relay/play/state/submit' ? ['song', 'video', 'program'].includes(value)
        : endpoint === 'play/start' ? value === 'song'
        : endpoint === 'top/song' ? ['0', '7', '96', '8', '16'].includes(String(value))
        : searchTypes.has(String(value));
      if (!accepted) return 'Unsupported type.';
    }
    if (key === 'sourceid' && (typeof value !== 'string' && typeof value !== 'number' || (String(value) !== '' && !validIds(value)))) return 'Invalid sourceid.';
    if (key === 'sourceid' && endpoint === 'scrobble' && String(value) === '') return 'sourceid is required.';
    if (['time', 'total', 'progress'].includes(key)) {
      const num = Number(value);
      if (!Number.isFinite(num) || num < 0 || num > 864000) return `Invalid parameter: ${key}.`;
      if (key === 'time' && (endpoint === 'scrobble/v1' || endpoint === 'scrobble') && num <= 0) return 'time must be positive.';
    }
    if (key === 'bitrate' && (!Number.isSafeInteger(Number(value)) || Number(value) < 1 || Number(value) > 10000000)) return 'Invalid bitrate.';
    if (key === 'fee' && ![0, 1, 4, 8].includes(Number(value))) return 'fee must be 0, 1, 4 or 8.';
    if (key === 'vip' && ![true, false, 'true', 'false'].includes(value)) return 'vip must be boolean.';
    if (key === 'source' && (typeof value !== 'string' || value.length > 50)) return 'Invalid source.';
    if (key === 'artist' && (typeof value !== 'string' || value.length > 200)) return 'artist must contain at most 200 characters.';
    if (key === 'end' && !['playend', 'interrupt'].includes(value)) return 'end must be playend or interrupt.';
    if (key === 'plv_accepted' && ![true, false, 'true', 'false'].includes(value)) return 'plv_accepted must be boolean.';
    if (key === 'sessionId' && (typeof value !== 'string' || !/^[A-Za-z0-9]{1,32}$/.test(value))) return 'Invalid sessionId.';
    if (key === 'playMode' && (typeof value !== 'string' || value.length > 32)) return 'Invalid playMode.';
    if (key === 'phone' && (typeof value !== 'string' || !/^\d{5,15}$/.test(value))) return 'Invalid phone number.';
    if (['ctcode', 'countrycode'].includes(key) && (typeof value !== 'string' || !/^[1-9]\d{0,3}$/.test(value))) return 'Invalid country code.';
    if (key === 'captcha' && (typeof value !== 'string' || !/^\d{4,8}$/.test(value))) return 'Invalid verification code.';
    if (key === 'password' && (typeof value !== 'string' || value.length < 1 || value.length > 128)) return 'Invalid password.';
    if (key === 'deviceName' && (typeof value !== 'string' || value.trim().length < 1 || value.trim().length > 60 || /[\r\n\0]/.test(value))) return 'deviceName must contain 1–60 characters without line breaks.';
    if (key === 'cursor' && (typeof value !== 'string' || value.length > 4096)) return 'Invalid cursor.';
    if (key === 'br' && (!['string', 'number'].includes(typeof value) || !Number.isSafeInteger(Number(value)) || Number(value) < 1 || Number(value) > 10000000)) return 'Invalid bitrate.';
    if (key === 'type_ids' && (typeof value !== 'string' || value.length > 200)) return 'Invalid type_ids.';
    if (key === 'reqUid' && (typeof value !== 'string' || value.length > 256)) return 'Invalid reqUid.';
    if (key === 'rightsGainMethod' && (!/^\d+$/.test(String(value)) || Number(value) < 1 || Number(value) > 10)) return 'Invalid rightsGainMethod.';
    if (key === 'creativeType' && (!/^\d+$/.test(String(value)) || Number(value) < 0 || Number(value) > 1000)) return 'Invalid creativeType.';
    if (['exposureTime', 'clickTime'].includes(key) && (!/^\d+$/.test(String(value)) || !Number.isSafeInteger(Number(value)))) return `${key} must be a nonnegative safe integer timestamp.`;
  }
  for (const required of spec.required || []) {
    if (!Object.hasOwn(body, required) || (body[required] === '' && !spec.allowEmpty?.includes(required))) return `Missing parameter: ${required}.`;
  }
  if (endpoint === 'login/cellphone' && Object.hasOwn(body, 'captcha') === Object.hasOwn(body, 'password')) {
    return 'Supply exactly one of captcha or password.';
  }
  if (endpoint === 'personal/fm/mode') {
    const sceneMode = body.mode === 'SCENE_RCMD';
    if (sceneMode && !Object.hasOwn(body, 'submode')) return 'Missing parameter: submode.';
    if (!sceneMode && Object.hasOwn(body, 'submode')) return 'submode is only valid for SCENE_RCMD.';
  }
  return null;
}
