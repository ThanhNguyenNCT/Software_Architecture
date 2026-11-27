-- T50 (issue #52): dữ liệu CHỈ cho stack đo tải. TEST ONLY. Chạy bằng `./run.sh seed` (luôn nhắm project
-- compose tmc-t50, không đụng stack demo tmc-attendance).
--
-- 1. Public key keyVersion 1 của docs/api/test-vectors/qr-v1.json (TEST_KEY_VERSION trong lib/qr-vectors.js).
--    Khóa riêng của nó công khai trong file đó, ai cũng ký được mã hợp lệ: KHÔNG BAO GIỜ nạp vào stack demo.
--    Nếu keyVersion 1 đã là khóa khác (ví dụ khóa thật do T42 sinh) thì báo lỗi, vì mọi mã k6 ký sẽ bị từ chối.
-- 2. Kiosk giả để mỗi nhà máy có 4 kiosk (BD-K01, BD-K02 đã có trong seed dev). Key = 't50-kiosk-key-' || id,
--    lưu SHA-256 hex giống ApiKeyHasher của backend.
-- Core là sổ gốc; ảnh chụp cấu hình mang cả hai xuống mọi edge trong ≤ 60 s (tmc.edge-config.republish-interval).
-- Chạy lại nhiều lần vẫn an toàn.

DO $$
DECLARE
    test_public_key CONSTANT BYTEA :=
        decode(translate('ZA94wMdYBwrC0BhEcsbXEFZFmnc1qQTfPEUSa_rBBmM', '-_', '+/') || '=', 'base64');
BEGIN
    INSERT INTO core.signing_key (key_version, public_key, status, not_before, not_after)
    VALUES (1, test_public_key, 'ACTIVE', '2026-11-01T00:00:00Z', '2027-11-01T00:00:00Z')
    ON CONFLICT (key_version) DO NOTHING;

    IF (SELECT public_key FROM core.signing_key WHERE key_version = 1) <> test_public_key THEN
        RAISE EXCEPTION 'core.signing_key keyVersion 1 đã là khóa khác khóa test: không đo tải trên stack này';
    END IF;
END
$$;

INSERT INTO core.kiosk (id, gate_id, api_key_hash)
SELECT id, gate_id, encode(sha256(convert_to('t50-kiosk-key-' || id, 'UTF8')), 'hex')
  FROM (VALUES ('BD-K03', 'BD-G03'), ('BD-K04', 'BD-G04'),
               ('LA-K01', 'LA-G01'), ('LA-K02', 'LA-G02'), ('LA-K03', 'LA-G03'), ('LA-K04', 'LA-G04'))
       AS test_kiosk (id, gate_id)
ON CONFLICT (id) DO NOTHING;
