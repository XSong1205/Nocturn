// QQ Music QRC lyric source. HTTP only: builds the GetPlayLyricInfo request and returns the raw
// (still encrypted) lyric fields. Decryption and QRC parsing are intentionally NOT done in this
// layer; they belong to the Kotlin side (see LyricParser in :local-api).
// The target host is hard-coded so the adapter can never be used as an arbitrary forwarder.
const ENDPOINT = 'https://u.y.qq.com/cgi-bin/musicu.fcg';
const MAX_RESPONSE_BYTES = 2 * 1024 * 1024;

function buildRequest(songmid) {
  return {
    comm: { ct: 24, cv: 0, format: 'json', uin: '0' },
    req: {
      module: 'music.musichallSong.PlayLyricInfo',
      method: 'GetPlayLyricInfo',
      param: { songMID: songmid, qrc: 1, crypt: 1, trans: 1, roma: 1 },
    },
  };
}

const text = (value) => (typeof value === 'string' ? value : '');

module.exports = function createQqQrc(axios) {
  return async function qqQrc(params) {
    // No cookie is forwarded: this source is anonymous (uin 0).
    const response = await axios.post(ENDPOINT, buildRequest(params.songmid), {
      timeout: 12000,
      headers: { 'Content-Type': 'application/json' },
      maxRedirects: 0,
      maxContentLength: MAX_RESPONSE_BYTES,
      validateStatus: (status) => status >= 200 && status < 300,
    });
    const info = response && response.data && response.data.req ? response.data.req.data : null;
    if (!info || typeof info !== 'object') return { status: 200, body: { code: 404, qrc: false, lyric: '', trans: '', roma: '' } };
    return {
      status: 200,
      body: {
        code: 200,
        // qrc === 1 means `lyric` is a hex ciphertext of word-by-word QRC data.
        qrc: Number(info.qrc) === 1,
        lyric: text(info.lyric),
        trans: text(info.trans),
        // Romanization (pronunciation) lyric: still encrypted, decrypted on the Kotlin side like `trans`.
        roma: text(info.roma),
      },
    };
  };
};
