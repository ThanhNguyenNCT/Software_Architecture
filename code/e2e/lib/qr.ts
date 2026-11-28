import QRCode from 'qrcode';

/** Vẽ một chuỗi bất kỳ thành SVG mã QR 600×600 (cùng mức sửa lỗi M như QRCodeSVG của web-portal). */
export async function qrSvg(text: string): Promise<string> {
  return QRCode.toString(text, { type: 'svg', errorCorrectionLevel: 'M', margin: 4, width: 600, color: { dark: '#111111', light: '#ffffff' } });
}

/**
 * Giữ nguyên payload, đổi một ký tự giữa phần chữ ký (`v1.<payload>.<sig>`, docs/api/qr-format.md).
 * Ký tự ở giữa chuỗi base64url nên độ dài và định dạng vẫn đúng: kiosk parse được rồi mới báo
 * `signature-invalid` (không phải `qr-malformed`).
 */
export function forgeSignature(code: string): string {
  const [v, payload, sig] = code.split('.');
  const i = Math.floor(sig.length / 2);
  const swapped = sig[i] === 'A' ? 'B' : 'A';
  return `${v}.${payload}.${sig.slice(0, i)}${swapped}${sig.slice(i + 1)}`;
}
