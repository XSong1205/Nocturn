// Node 18 (the pinned nodejs-mobile runtime) has no built-in zstd. NCBL v3 always expects a
// zstd stream, so upstream's gzip fallback makes the upload undecodable. A minimal zstd frame
// made of Raw_Block entries is valid RFC 8878 output and needs no native/WASM dependency; the
// listening-log payload is tiny, so "stored then compressed" is sufficient.
const ZSTD_MAGIC_LE = Buffer.from([0x28, 0xb5, 0x2f, 0xfd]);
const MAX_RAW_BLOCK = 128 * 1024;

function zstdCompressSync(input) {
  const data = Buffer.isBuffer(input)
    ? input
    : Buffer.from(input.buffer, input.byteOffset, input.byteLength);
  if (data.length > 0xffffffff) throw new RangeError('zstd fallback input is too large.');
  // Frame_Header_Descriptor: FCS flag 2 (4-byte content size), Single_Segment_flag = 1.
  const header = Buffer.alloc(9);
  ZSTD_MAGIC_LE.copy(header, 0);
  header[4] = 0xa0;
  header.writeUInt32LE(data.length, 5);
  if (data.length === 0) {
    const empty = Buffer.from([0x01, 0x00, 0x00]); // last Raw_Block of size 0
    return Buffer.concat([header, empty]);
  }
  const parts = [header];
  for (let offset = 0; offset < data.length; offset += MAX_RAW_BLOCK) {
    const length = Math.min(MAX_RAW_BLOCK, data.length - offset);
    const last = offset + length >= data.length;
    const blockHeader = (last ? 1 : 0) | (length << 3); // Block_Type = Raw_Block (0)
    const blockHead = Buffer.allocUnsafe(3);
    blockHead[0] = blockHeader & 0xff;
    blockHead[1] = (blockHeader >>> 8) & 0xff;
    blockHead[2] = (blockHeader >>> 16) & 0xff;
    parts.push(blockHead, data.subarray(offset, offset + length));
  }
  return Buffer.concat(parts);
}

module.exports = zstdCompressSync;
module.exports.zstdCompressSync = zstdCompressSync;
