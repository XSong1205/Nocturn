// Single-action playback log report: `startplay` on 最近播放.
// The official desktop client uploads this as soon as a track starts, which is why a song appears
// in 最近播放 without waiting for the scrobble threshold. `scrobble.js` only sends it at the end of
// a listen, so the mobile app needs this explicit route to report playback information on start.
const createOption = require('@neteasecloudmusicapienhanced/api/util/option.js');
const { APP_CONF } = require('@neteasecloudmusicapienhanced/api/util/config.json');

module.exports = function createPlayStart(request) {
  return async function playStart(query) {
    const songId = String(query.id);
    // `content` mirrors the client format ("id=<source list id>"); an unknown source stays empty
    // rather than leaking the literal "undefined" into the log entry.
    const sourceId = query.sourceid === undefined ? '' : String(query.sourceid);
    const logs = JSON.stringify([
      {
        action: 'startplay',
        json: {
          id: songId,
          type: query.type || 'song',
          mainsite: '1',
          mainsiteWeb: '1',
          content: `id=${sourceId}`,
        },
      },
    ]);
    // `feedback/weblog` is only served by the client-log domain with eapi encryption.
    const option = createOption(query, 'eapi');
    option.domain = APP_CONF.clDomian;
    const result = await request('/api/feedback/weblog', { logs }, option);
    const body = result?.body ?? {};
    return { status: 200, body: { code: body.code ?? 200, data: body } };
  };
};
