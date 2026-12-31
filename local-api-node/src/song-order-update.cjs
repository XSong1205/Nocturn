// Reorders a music playlist's tracks in one explicit submission. Accepts either the comma-separated
// local form or the documented JSON-array form and always sends the array string upstream expects.
const createOption = require('@neteasecloudmusicapienhanced/api/util/option.js');

function parseIds(raw) {
  if (typeof raw !== 'string') return [];
  if (raw.startsWith('[')) {
    if (!raw.endsWith(']')) return [];
    const inner = raw.slice(1, -1).trim();
    if (!inner) return [];
    // Parse array tokens as strings without Number conversion so 19-digit song IDs keep precision.
    return inner.split(',').map((part) => part.trim().replace(/^"|"$/g, '')).filter(Boolean);
  }
  return raw.split(',').filter(Boolean);
}

module.exports = async function songOrderUpdate(query, request) {
  const data = {
    pid: query.pid,
    trackIds: JSON.stringify(parseIds(query.ids)),
    op: 'update',
  };
  try {
    return await request('/api/playlist/manipulate/tracks', data, createOption(query));
  } catch (error) {
    // Duplicate/unavailable track business denials remain visible to the caller, never retried.
    if (error?.body?.code === 512) return { status: 200, body: error.body };
    throw error;
  }
};
module.exports.parseIds = parseIds;
