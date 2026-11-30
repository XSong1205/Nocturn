// QQ Music song search, used only to resolve a songmid for the QRC lyric source.
// Hosts are hard-coded so the adapter can never act as an arbitrary forwarder. No cookie is forwarded.
const MUSICU = 'https://u.y.qq.com/cgi-bin/musicu.fcg';
const LEGACY = 'https://c.y.qq.com/soso/fcgi-bin/search_for_qq_cp';

const str = (value) => (typeof value === 'string' ? value : '');
const num = (value) => (Number.isFinite(Number(value)) ? Number(value) : 0);
const names = (singers) => (Array.isArray(singers) ? singers.map((s) => str(s && s.name)).filter(Boolean) : []);

module.exports = function createQqSearch(axios) {
  const options = { timeout: 12000, maxRedirects: 0, maxContentLength: 2 * 1024 * 1024, validateStatus: (s) => s >= 200 && s < 300 };

  async function viaMusicu(keywords) {
    const body = {
      comm: { ct: '19', cv: '1859', uin: '0' },
      req: { method: 'DoSearchForQQMusicDesktop', module: 'music.search.SearchCgiService', param: { grp: 1, num_per_page: 10, page_num: 1, query: keywords, search_type: 0 } },
    };
    const response = await axios.post(MUSICU, body, { ...options, headers: { 'Content-Type': 'application/json' } });
    const list = response && response.data && response.data.req && response.data.req.data && response.data.req.data.body && response.data.req.data.body.song && response.data.req.data.body.song.list;
    return Array.isArray(list) ? list.map((i) => ({ mid: str(i.mid), name: str(i.name), artists: names(i.singer), durationSec: num(i.interval) })).filter((s) => s.mid) : [];
  }

  // musicu randomly answers code 2001 with an empty list for anonymous callers; the legacy endpoint needs no login.
  async function viaLegacy(keywords) {
    const response = await axios.get(LEGACY, { ...options, params: { w: keywords, p: 1, n: 10, format: 'json', platform: 'h5' } });
    const list = response && response.data && response.data.data && response.data.data.song && response.data.data.song.list;
    return Array.isArray(list) ? list.map((i) => ({ mid: str(i.songmid), name: str(i.songname), artists: names(i.singer), durationSec: num(i.interval) })).filter((s) => s.mid) : [];
  }

  return async function qqSearch(params) {
    let songs = [];
    let musicuError;
    try { songs = await viaMusicu(params.keywords); } catch (error) { musicuError = error; }
    if (songs.length === 0) {
      // A legacy failure is a real failure only when musicu failed too; an empty list from a healthy endpoint is a normal result.
      try { songs = await viaLegacy(params.keywords); } catch (error) { if (musicuError) throw error; }
    }
    return { status: 200, body: { code: 200, songs } };
  };
};
