package vn.edu.hcmut.tmc.qr;

/**
 * Kết quả của {@link QrCodeVerifier}.
 *
 * @param problem    slug lỗi ({@code qr-malformed}, {@code key-unknown}, {@code signature-invalid},
 *                   {@code qr-expired}); null khi hợp lệ
 * @param employeeId các trường giải từ mã; null khi qr-malformed. Chỉ đáng tin khi {@code problem} là null
 *                   hoặc qr-expired (chữ ký đã đúng)
 * @param nonce      base64url 11 ký tự, như cột {@code nonce} và trường {@code nonce} của API
 */
public record QrCheck(String problem, Long employeeId, Long timeStep, Integer keyVersion, String nonce) {

    public boolean valid() {
        return problem == null;
    }

    public boolean decoded() {
        return employeeId != null;
    }
}
