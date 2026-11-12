// Xác minh Ed25519: WebCrypto trước, @noble/ed25519 khi trình duyệt chưa hỗ trợ (tech-stack.md 2.9).

import { verifyAsync } from '@noble/ed25519';

export type Ed25519Verifier = (
  publicKey: Uint8Array,
  signature: Uint8Array,
  data: Uint8Array,
) => Promise<boolean>;

/** Fallback thuần JS. `zip215: false` để theo RFC 8032 như JDK ở backend. */
export const nobleVerify: Ed25519Verifier = (publicKey, signature, data) =>
  verifyAsync(signature, data, publicKey, { zip215: false }).catch(() => false);

export const webCryptoVerify: Ed25519Verifier = async (publicKey, signature, data) => {
  const key = await crypto.subtle.importKey('raw', publicKey as BufferSource, { name: 'Ed25519' }, false, ['verify']);
  return crypto.subtle.verify({ name: 'Ed25519' }, key, signature as BufferSource, data as BufferSource);
};

let supportsWebCrypto: Promise<boolean> | undefined;

function detectWebCrypto(): Promise<boolean> {
  supportsWebCrypto ??= (async () => {
    try {
      if (!globalThis.crypto?.subtle) return false;
      // Khóa 32 byte bất kỳ: chỉ cần biết trình duyệt có nhận thuật toán Ed25519 hay không.
      const probe = new Uint8Array(32);
      probe[0] = 1;
      await crypto.subtle.importKey('raw', probe, { name: 'Ed25519' }, false, ['verify']);
      return true;
    } catch {
      return false;
    }
  })();
  return supportsWebCrypto;
}

/** Verifier mặc định của kiosk. Lỗi khi import khóa (khóa hỏng) coi là chữ ký sai. */
export const defaultVerify: Ed25519Verifier = async (publicKey, signature, data) => {
  if (await detectWebCrypto()) {
    try {
      return await webCryptoVerify(publicKey, signature, data);
    } catch {
      return false;
    }
  }
  return nobleVerify(publicKey, signature, data);
};
