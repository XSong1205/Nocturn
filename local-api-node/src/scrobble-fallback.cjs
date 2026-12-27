// Documented non-encrypted 听歌打卡 `/scrobble` (required id + sourceid, optional time).
// The upstream desktop module always answers `{code: 200, data: 'success'}` on its outer
// envelope, even when the inner startplay/play eapi calls fail, so only inner codes prove
// delivery. Web-player logs are a fallback for failures only; their own code is checked
// strictly and abnormal/malformed responses never masquerade as code 200.

function isObject(value) {
  return value !== null && typeof value === 'object' && !Array.isArray(value);
}

function numericCode(body) {
  if (!isObject(body)) return null;
  const raw = body.code;
  const value = typeof raw === 'number' ? raw
    : typeof raw === 'string' && /^-?\d+$/.test(raw.trim()) ? Number(raw.trim()) : NaN;
  return Number.isInteger(value) ? value : null;
}

function logSucceeded(entry) {
  return isObject(entry) && numericCode(entry) === 200;
}

function primarySucceeded(result) {
  const body = result?.body;
  if (!isObject(body) || numericCode(body) !== 200) return false;
  const details = body.details;
  if (!isObject(details)) return false;
  return logSucceeded(details.startplay) && logSucceeded(details.play);
}

function normalizedResult(result, fallbackCode = 502) {
  const code = numericCode(result?.body);
  if (isObject(result?.body) && code !== null) {
    return { status: 200, body: { ...result.body, code } };
  }
  return { status: 200, body: { code: fallbackCode, msg: 'Scrobble upload failed.' } };
}

/**
 * @param primary - non-encrypted desktop scrobble call returning `{ status, body }`
 * @param web - official web log uploader `(action, params) => { status, body }`
 */
module.exports = function createScrobbleFallback({ primary, web }) {
  return async function report(params, cookie) {
    let primaryResult = null;
    try {
      primaryResult = await primary(params, cookie);
    } catch {
      primaryResult = null;
    }
    if (primarySucceeded(primaryResult)) return primaryResult;

    try {
      const start = await web('startPlay', params);
      if (numericCode(start?.body) !== 200) return normalizedResult(start);
      return normalizedResult(await web('play', params));
    } catch (fallbackError) {
      return {
        status: 200,
        body: {
          code: numericCode(fallbackError?.body) ?? 502,
          msg: 'Scrobble upload failed.',
        },
      };
    }
  };
};
module.exports.primarySucceeded = primarySucceeded;
