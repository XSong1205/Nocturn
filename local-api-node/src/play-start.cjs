// Single-action playback log report: `startplay` for 最近播放.
// The desktop client uploads this as soon as playback starts, so the track appears in 最近播放
// without waiting for the listen round to settle. It deliberately stays on the PC eapi endpoint
// rather than the web-player log domain used only as the scrobble fallback.
const createOption = require('@neteasecloudmusicapienhanced/api/util/option.js');
const { APP_CONF } = require('@neteasecloudmusicapienhanced/api/util/config.json');

module.exports = function createPlayStart(request) {
  return async function playStart(query) {
    const songId = String(query.id);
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
    const option = createOption(query, 'eapi');
    option.domain = APP_CONF.clDomian;
    const result = await request('/api/feedback/weblog', { logs }, option);
    const body = result?.body ?? {};
    return { status: 200, body: { code: body.code ?? 200, data: body } };
  };
};
