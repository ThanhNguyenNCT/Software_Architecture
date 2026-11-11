package vn.edu.hcmut.tmc.edgesync;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Ảnh chụp cấu hình core gửi xuống edge. Luôn là bản đầy đủ (không phải thay đổi từng phần), nên
 * mất hay trùng message đều không sai: edge chỉ cần bản có {@code version} lớn nhất trong cùng
 * {@code epoch}.
 *
 * <p>{@code epoch}: UUID trong {@code core.edge_config_epoch}, đổi khi database core được tạo lại (sequence
 * version chạy lại từ 1). Edge áp ảnh chụp có epoch khác bản đang giữ dù version nhỏ hơn.
 */
public record EdgeConfigSnapshot(String epoch, long version, Instant issuedAt, List<PublicKeyEntry> keys,
        List<KioskEntry> kiosks, List<Long> revokedEmployeeIds) {

    /** {@code publicKey}: 32 byte Ed25519 thô, base64url không padding. */
    public record PublicKeyEntry(int keyVersion, String alg, String publicKey, String status, Instant notBefore,
            Instant notAfter) {
    }

    /** {@code apiKeyHash}: SHA-256 hex của X-Kiosk-Key; key gốc không bao giờ được lưu. */
    public record KioskEntry(String id, String gateId, String apiKeyHash, String status) {
    }

    /** Các {@link EdgeConfigContributor} ghi phần của mình vào đây. */
    public static final class Builder {

        private final List<PublicKeyEntry> keys = new ArrayList<>();
        private final List<KioskEntry> kiosks = new ArrayList<>();
        private final List<Long> revokedEmployeeIds = new ArrayList<>();

        public Builder addKey(PublicKeyEntry key) {
            keys.add(key);
            return this;
        }

        public Builder addKiosk(KioskEntry kiosk) {
            kiosks.add(kiosk);
            return this;
        }

        public Builder addRevokedEmployee(long employeeId) {
            revokedEmployeeIds.add(employeeId);
            return this;
        }

        EdgeConfigSnapshot build(String epoch, long version, Instant issuedAt) {
            return new EdgeConfigSnapshot(epoch, version, issuedAt, List.copyOf(keys), List.copyOf(kiosks),
                    List.copyOf(revokedEmployeeIds));
        }
    }
}
