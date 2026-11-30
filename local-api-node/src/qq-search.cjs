// QQ Music song search, used only to resolve a songmid for the QRC lyric source.
// Host is hard-coded so the adapter can never act as an arbitrary forwarder. No cookie is forwarded.
//
// Only the legacy search_for_qq_cp endpoint is used. Measured against musicu on the same keywords, musicu answered
// code 2001 with an empty list on every request (20/20, with and without headers) while this endpoint returned ten
// rows 10/10 times in about 160 ms, so the extra round trip never paid off.
// This endpoint answers HTTP 200 with an empty list unless a y.qq.com Referer is present; the User-Agent makes no
// difference (verified: Referer alone returns rows, any User-Agent alone returns none). listen1 gets the Referer
// free from the browser it runs in.
// Note it appends version tags to the name ("渡铃 (Remix)"); the Kotlin matcher tolerates that.
const LEGACY = 'https://c.y.qq.com/soso/fcgi-bin/search_for_qq_cp';
const REQUIRED_HEADERS = { Referer: 'https://y.qq.com/' };

const str = (value) => (typeof value === 'string' ? value : '');
const num = (value) => (Number.isFinite(Number(value)) ? Number(value) : 0);
const names = (singers) => (Array.isArray(singers) ? singers.map((s) => str(s && s.name)).filter(Boolean) : []);

module.exports = function createQqSearch(axios) {
  return async function qqSearch(params) {
    const response = await axios.get(LEGACY, {
      timeout: 12000,
      maxRedirects: 0,
      maxContentLength: 2 * 1024 * 1024,
      validateStatus: (s) => s >= 200 && s < 300,
      headers: REQUIRED_HEADERS,
      params: { w: params.keywords, p: 1, n: 10, format: 'json', platform: 'h5' },
    });
    const list = response && response.data && response.data.data && response.data.data.song && response.data.data.song.list;
    const songs = Array.isArray(list)
      ? list.map((i) => ({ mid: str(i.songmid), name: str(i.songname), artists: names(i.singer), durationSec: num(i.interval) })).filter((s) => s.mid)
      : [];
    return { status: 200, body: { code: 200, songs } };
  };
};
