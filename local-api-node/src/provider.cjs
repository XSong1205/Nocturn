// Independent adapter around explicitly selected upstream API modules. No upstream HTTP server is loaded.
const fs = require('node:fs');
const path = require('node:path');
const { randomBytes } = require('node:crypto');
const zlib = require('node:zlib');
if (typeof zlib.zstdCompressSync !== 'function') {
  zlib.zstdCompressSync = require('./zstd-fallback.cjs');
}
const providerParameters = require('./provider-parameters.cjs');

module.exports = function createProvider(dataDirectory) {
  fs.mkdirSync(dataDirectory, { recursive: true });
  // Upstream uses os.tmpdir() for key caches. Set it before loading any upstream module.
  process.env.TMPDIR = dataDirectory;
  process.env.TMP = dataDirectory;
  process.env.TEMP = dataDirectory;
  const anonymousPath = path.join(dataDirectory, 'anonymous_token');
  if (!fs.existsSync(anonymousPath)) fs.writeFileSync(anonymousPath, '', { mode: 0o600 });
  const devicePath = path.join(dataDirectory, 'device-id');
  if (!fs.existsSync(devicePath)) fs.writeFileSync(devicePath, randomBytes(26).toString('hex').toUpperCase(), { mode: 0o600 });
  global.deviceId = fs.readFileSync(devicePath, 'utf8').trim();
  const modules = {
  'login/qr/key': require('@neteasecloudmusicapienhanced/api/module/login_qr_key.js'),
  'login/qr/create': require('@neteasecloudmusicapienhanced/api/module/login_qr_create.js'),
  'login/qr/check': require('@neteasecloudmusicapienhanced/api/module/login_qr_check.js'),
  'login/status': require('@neteasecloudmusicapienhanced/api/module/login_status.js'),
  'login/refresh': require('@neteasecloudmusicapienhanced/api/module/login_refresh.js'),
  'register/anonimous': require('@neteasecloudmusicapienhanced/api/module/register_anonimous.js'),
  'captcha/sent': require('@neteasecloudmusicapienhanced/api/module/captcha_sent.js'),
  'captcha/sent/v1': require('@neteasecloudmusicapienhanced/api/module/captcha_sent_v1.js'),
  'captcha/verify': require('@neteasecloudmusicapienhanced/api/module/captcha_verify.js'),
  'login/cellphone': require('@neteasecloudmusicapienhanced/api/module/login_cellphone.js'),
  logout: require('@neteasecloudmusicapienhanced/api/module/logout.js'),
  'deviceinfo/center/upload': require('@neteasecloudmusicapienhanced/api/module/deviceinfo_center_upload.js'),
  search: require('@neteasecloudmusicapienhanced/api/module/search.js'),
  cloudsearch: require('@neteasecloudmusicapienhanced/api/module/cloudsearch.js'),
  'search/suggest': require('@neteasecloudmusicapienhanced/api/module/search_suggest.js'),
  'search/default': require('@neteasecloudmusicapienhanced/api/module/search_default.js'),
  'search/hot/detail': require('@neteasecloudmusicapienhanced/api/module/search_hot_detail.js'),
  'song/detail': require('@neteasecloudmusicapienhanced/api/module/song_detail.js'),
  'song/url/v1': require('@neteasecloudmusicapienhanced/api/module/song_url_v1.js'),
  'check/music': require('@neteasecloudmusicapienhanced/api/module/check_music.js'),
  'song/music/detail': require('@neteasecloudmusicapienhanced/api/module/song_music_detail.js'),
  lyric: require('@neteasecloudmusicapienhanced/api/module/lyric.js'),
  'lyric/new': require('@neteasecloudmusicapienhanced/api/module/lyric_new.js'),
  personalized: require('@neteasecloudmusicapienhanced/api/module/personalized.js'),
  'personalized/newsong': require('@neteasecloudmusicapienhanced/api/module/personalized_newsong.js'),
  'recommend/resource': require('@neteasecloudmusicapienhanced/api/module/recommend_resource.js'),
  'recommend/songs': require('@neteasecloudmusicapienhanced/api/module/recommend_songs.js'),
  'homepage/block/page': require('@neteasecloudmusicapienhanced/api/module/homepage_block_page.js'),
  banner: require('@neteasecloudmusicapienhanced/api/module/banner.js'),
  toplist: require('@neteasecloudmusicapienhanced/api/module/toplist.js'),
  'toplist/detail': require('@neteasecloudmusicapienhanced/api/module/toplist_detail.js'),
  'playlist/catlist': require('@neteasecloudmusicapienhanced/api/module/playlist_catlist.js'),
  'playlist/hot': require('@neteasecloudmusicapienhanced/api/module/playlist_hot.js'),
  'playlist/highquality/tags': require('@neteasecloudmusicapienhanced/api/module/playlist_highquality_tags.js'),
  'top/playlist': require('@neteasecloudmusicapienhanced/api/module/top_playlist.js'),
  'top/playlist/highquality': require('@neteasecloudmusicapienhanced/api/module/top_playlist_highquality.js'),
  'playlist/detail': require('@neteasecloudmusicapienhanced/api/module/playlist_detail.js'),
  'playlist/track/all': require('@neteasecloudmusicapienhanced/api/module/playlist_track_all.js'),
  'playlist/subscribe': require('@neteasecloudmusicapienhanced/api/module/playlist_subscribe.js'),
  'playlist/create': require('@neteasecloudmusicapienhanced/api/module/playlist_create.js'),
  'playlist/delete': require('@neteasecloudmusicapienhanced/api/module/playlist_delete.js'),
  'playlist/tracks': require('./playlist-tracks.cjs'),
  'song/order/update': require('./song-order-update.cjs'),
  'playlist/name/update': require('@neteasecloudmusicapienhanced/api/module/playlist_name_update.js'),
  'playlist/desc/update': require('@neteasecloudmusicapienhanced/api/module/playlist_desc_update.js'),
  'playlist/tags/update': require('@neteasecloudmusicapienhanced/api/module/playlist_tags_update.js'),
  'user/detail': require('@neteasecloudmusicapienhanced/api/module/user_detail.js'),
  'vip/info/v2': require('@neteasecloudmusicapienhanced/api/module/vip_info_v2.js'),
  'user/account': require('@neteasecloudmusicapienhanced/api/module/user_account.js'),
  'user/subcount': require('@neteasecloudmusicapienhanced/api/module/user_subcount.js'),
  'user/level': require('@neteasecloudmusicapienhanced/api/module/user_level.js'),
  'listen/data/total': require('@neteasecloudmusicapienhanced/api/module/listen_data_total.js'),
  'playmode/intelligence/list': require('@neteasecloudmusicapienhanced/api/module/playmode_intelligence_list.js'),
  'user/playlist': require('@neteasecloudmusicapienhanced/api/module/user_playlist.js'),
  'user/playlist/create': require('@neteasecloudmusicapienhanced/api/module/user_playlist_create.js'),
  'user/playlist/collect': require('@neteasecloudmusicapienhanced/api/module/user_playlist_collect.js'),
  'record/recent/song': require('@neteasecloudmusicapienhanced/api/module/record_recent_song.js'),
  likelist: require('@neteasecloudmusicapienhanced/api/module/likelist.js'),
  like: require('@neteasecloudmusicapienhanced/api/module/like.js'),
  'song/like': require('@neteasecloudmusicapienhanced/api/module/song_like.js'),
  album: require('@neteasecloudmusicapienhanced/api/module/album.js'),
  'album/sub': require('@neteasecloudmusicapienhanced/api/module/album_sub.js'),
  'album/sublist': require('@neteasecloudmusicapienhanced/api/module/album_sublist.js'),
  artists: require('@neteasecloudmusicapienhanced/api/module/artists.js'),
  'artist/detail': require('@neteasecloudmusicapienhanced/api/module/artist_detail.js'),
  'artist/follow/count': require('@neteasecloudmusicapienhanced/api/module/artist_follow_count.js'),
  'artist/album': require('@neteasecloudmusicapienhanced/api/module/artist_album.js'),
  'artist/songs': require('@neteasecloudmusicapienhanced/api/module/artist_songs.js'),
  'artist/sub': require('@neteasecloudmusicapienhanced/api/module/artist_sub.js'),
  'artist/sublist': require('@neteasecloudmusicapienhanced/api/module/artist_sublist.js'),
  'personal/fm': require('@neteasecloudmusicapienhanced/api/module/personal_fm.js'),
  'personal/fm/mode': require('@neteasecloudmusicapienhanced/api/module/personal_fm_mode.js'),
  'fm_trash': require('@neteasecloudmusicapienhanced/api/module/fm_trash.js'),
  'ad/listening/rights': require('@neteasecloudmusicapienhanced/api/module/ad_listening_rights.js'),
  'ad/listening/rights/gain': require('@neteasecloudmusicapienhanced/api/module/ad_listening_rights_gain.js'),
  'ad/get': require('@neteasecloudmusicapienhanced/api/module/ad_get.js'),
  'register/checktoken/v3': require('@neteasecloudmusicapienhanced/api/module/register_checktoken_v3.js'),
  scrobble: require('@neteasecloudmusicapienhanced/api/module/scrobble.js'),
  'relay/play/state/submit': require('@neteasecloudmusicapienhanced/api/module/relay_play_state_submit.js'),
  'top/song': require('@neteasecloudmusicapienhanced/api/module/top_song.js'),
  };
  const axios = require('axios').default;
  axios.defaults.timeout = 12000;
  const qqQrc = require('./qq-qrc.cjs')(axios);
  const qqSearch = require('./qq-search.cjs')(axios);
  const playStart = require('./play-start.cjs');
  const createWebLog = require('./weblog.cjs');
  const createScrobbleFallback = require('./scrobble-fallback.cjs');
  const createScrobbleV1 = require('./scrobble-v1.cjs');
  const { cookieToJson } = require('@neteasecloudmusicapienhanced/api/util/index.js');
  const request = require('@neteasecloudmusicapienhanced/api/util/request.js');
  const reportWebLog = createWebLog();
  const reportPlayStarted = playStart(request);
  const reportScrobble = createScrobbleFallback({
    primary: (params, cookie) => modules.scrobble(providerParameters(params, cookie), request),
    web: reportWebLog,
  });
  const reportScrobbleV1 = createScrobbleV1();
  const registerXeapi = require('@neteasecloudmusicapienhanced/api/module/register_xeapikey.js');
  let keyPromise;
  let keyDeviceId;
  async function ensureXeapiKey() {
    if (keyDeviceId !== global.deviceId) { keyPromise = undefined; keyDeviceId = global.deviceId; }
    if (!keyPromise) {
      keyPromise = (async () => {
        const keyPath = path.join(dataDirectory, 'xeapi_public_key');
        let current = {};
        try { current = JSON.parse(fs.readFileSync(keyPath, 'utf8')); } catch { /* cold start */ }
        if (current.sk && current.deviceId === global.deviceId) return;
        const result = await registerXeapi({ deviceId: global.deviceId }, null);
        if (!result?.body?.sk) throw new Error('Missing upstream key.');
        fs.writeFileSync(keyPath, JSON.stringify(result.body), { mode: 0o600 });
      })().catch((error) => { keyPromise = undefined; throw error; });
    }
    return keyPromise;
  }
  return async function provider(endpoint, params) {
    if (endpoint === 'qq/lyric/qrc') return qqQrc(params);
    if (endpoint === 'qq/search') return qqSearch(params);
    if (endpoint === 'scrobble/v1') return reportScrobbleV1(params);
    const cookie = cookieToJson(params.cookie || '');
    // PC-oriented reporting stays on the desktop eapi log route. The web-player uploader is
    // used only inside reportScrobble as the fallback when the non-encrypted scrobble fails.
    if (endpoint === 'play/start') return reportPlayStarted(providerParameters(params, cookie));
    if (endpoint === 'scrobble') return reportScrobble(params, cookie);
    const handler = modules[endpoint];
    if (!handler) throw new Error('Unsupported endpoint.');
    if (endpoint === 'song/url/v1' || endpoint === 'register/anonimous' || endpoint === 'ad/get' || endpoint === 'ad/listening/rights' || endpoint === 'ad/listening/rights/gain') await ensureXeapiKey();
    if (endpoint === 'song/url/v1' && params.level === 'dolby' && !cookie.os) {
      cookie.os = 'pc';
    }
    try {
      const result = await handler(providerParameters(params, cookie), request);
      if (endpoint === 'register/anonimous' && result?.body?.cookie) {
        const parsed = cookieToJson(result.body.cookie);
        if (parsed.MUSIC_A) {
          fs.writeFileSync(anonymousPath, parsed.MUSIC_A, { mode: 0o600 });
        }
      }
      return result;
    } finally {
      // Guest registration rotates upstream global.deviceId. Persist it even if the request fails
      // so the next process/key bootstrap uses the same identity rather than a stale device file.
      if (endpoint === 'register/anonimous') fs.writeFileSync(devicePath, global.deviceId, { mode: 0o600 });
    }
  };
};
