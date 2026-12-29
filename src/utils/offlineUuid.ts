/**
 * Deterministic local Minecraft Java offline UUID v3 generator ("OfflinePlayer:<username>")
 * plus strict Minecraft username validation. Zero external network calls.
 */

export const MINECRAFT_USERNAME_REGEX = /^[A-Za-z0-9_]{3,16}$/;

export function validateMinecraftUsername(raw: string): string | null {
  const name = raw.trim();
  if (!name) return 'Username is required.';
  if (name.length < 3 || name.length > 16) {
    return 'Username must be between 3 and 16 characters.';
  }
  if (!MINECRAFT_USERNAME_REGEX.test(name)) {
    return 'Only letters (A–Z, a–z), numbers (0–9), and underscore (_) are allowed.';
  }
  return null;
}

// Minimal pure-JS MD5 matching Java's MessageDigest.getInstance("MD5") / UUID.nameUUIDFromBytes
function md5Bytes(str: string): Uint8Array {
  const utf8 = new TextEncoder().encode(str);
  const origBitLen = utf8.length * 8;
  const padLen = ((56 - ((utf8.length + 1) % 64)) + 64) % 64;
  const data = new Uint8Array(utf8.length + 1 + padLen + 8);
  data.set(utf8, 0);
  data[utf8.length] = 0x80;

  const dv = new DataView(data.buffer);
  dv.setUint32(data.length - 8, origBitLen >>> 0, true);
  dv.setUint32(data.length - 4, Math.floor(origBitLen / 0x100000000), true);

  const s = [
    7, 12, 17, 22, 7, 12, 17, 22, 7, 12, 17, 22, 7, 12, 17, 22,
    5, 9, 14, 20, 5, 9, 14, 20, 5, 9, 14, 20, 5, 9, 14, 20,
    4, 11, 16, 23, 4, 11, 16, 23, 4, 11, 16, 23, 4, 11, 16, 23,
    6, 10, 15, 21, 6, 10, 15, 21, 6, 10, 15, 21, 6, 10, 15, 21,
  ];
  const K = new Uint32Array(64);
  for (let i = 0; i < 64; i++) {
    K[i] = Math.floor(Math.abs(Math.sin(i + 1)) * 0x100000000) >>> 0;
  }

  let a0 = 0x67452301;
  let b0 = 0xefcdab89;
  let c0 = 0x98badcfe;
  let d0 = 0x10325476;

  const M = new Uint32Array(16);
  for (let offset = 0; offset < data.length; offset += 64) {
    for (let j = 0; j < 16; j++) {
      M[j] = dv.getUint32(offset + j * 4, true);
    }
    let A = a0;
    let B = b0;
    let C = c0;
    let D = d0;
    for (let i = 0; i < 64; i++) {
      let F = 0;
      let g = 0;
      if (i < 16) {
        F = (B & C) | (~B & D);
        g = i;
      } else if (i < 32) {
        F = (D & B) | (~D & C);
        g = (5 * i + 1) % 16;
      } else if (i < 48) {
        F = B ^ C ^ D;
        g = (3 * i + 5) % 16;
      } else {
        F = C ^ (B | ~D);
        g = (7 * i) % 16;
      }
      F = (F + A + K[i] + M[g]) >>> 0;
      A = D;
      D = C;
      C = B;
      B = (B + ((F << s[i]) | (F >>> (32 - s[i])))) >>> 0;
    }
    a0 = (a0 + A) >>> 0;
    b0 = (b0 + B) >>> 0;
    c0 = (c0 + C) >>> 0;
    d0 = (d0 + D) >>> 0;
  }

  const out = new Uint8Array(16);
  const outDv = new DataView(out.buffer);
  outDv.setUint32(0, a0, true);
  outDv.setUint32(4, b0, true);
  outDv.setUint32(8, c0, true);
  outDv.setUint32(12, d0, true);
  return out;
}

/**
 * Computes exact Minecraft Java offline UUID v3 matching Java's
 * UUID.nameUUIDFromBytes(("OfflinePlayer:" + username).getBytes(UTF_8)).
 */
export function generateOfflineUuid(username: string): string {
  const bytes = md5Bytes(`OfflinePlayer:${username.trim()}`);
  bytes[6] = (bytes[6] & 0x0f) | 0x30; // version 3
  bytes[8] = (bytes[8] & 0x3f) | 0x80; // IETF variant
  const hex = Array.from(bytes, (b) => b.toString(16).padStart(2, '0')).join('');
  return `${hex.slice(0, 8)}-${hex.slice(8, 12)}-${hex.slice(12, 16)}-${hex.slice(16, 20)}-${hex.slice(20)}`;
}
