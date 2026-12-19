// Primary 听歌打卡 uses the documented non-encrypted desktop `/scrobble` flow (id, sourceid,
// time). The official web-player logs are only a fallback because the account was authorized
// through the PC client and directly exercising the web API can trigger risk control.
function primarySucceeded(result) {
  const body = result?.body;
  if (Number(body?.code) !== 200 && body?.data !== 'success') return false;
  const details = body?.details;
  if (!details) return true;
  return [details.startplay, details.play]
    .filter(Boolean)
    .every((entry) => Number(entry?.code) === 200 || entry?.data === 'success');
}

/**
 * @param primary - non-encrypted desktop scrobble call returning `{ status, body }`
 * @param web - official web log uploader `(action, params) => { status, body }`
 */
module.exports = function createScrobbleFallback({ primary, web }) {
  return async function report(params, cookie) {
    let primaryResult = null;
    let primaryError = null;
    try {
      primaryResult = await primary(params, cookie);
    } catch (error) {
      primaryError = error;
    }
    if (primaryResult && primarySucceeded(primaryResult)) return primaryResult;

    try {
      const start = await web('startPlay', params);
      if (Number(start?.body?.code) !== 200) return start;
      return await web('play', params);
    } catch (fallbackError) {
      throw primaryError || fallbackError;
    }
  };
};
module.exports.primarySucceeded = primarySucceeded;
