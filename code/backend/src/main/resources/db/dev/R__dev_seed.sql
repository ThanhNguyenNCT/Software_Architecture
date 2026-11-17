-- Dữ liệu mẫu CHỈ cho profile dev (spring.flyway.locations thêm classpath:db/dev).
-- Không có secret thật: mật khẩu và API key dưới đây là giá trị demo công khai.
--   Tài khoản: E001, E002, E003 (EMPLOYEE), G001 (GUARD), A001 (ADMIN, EMPLOYEE) — mật khẩu: dev-password
--   E900: nhân viên đã bị thu hồi (REVOKED, không có tài khoản) để demo danh sách thu hồi ở kiosk.
--   Kiosk: BD-K01 (cổng BD-G01) key "dev-kiosk-key-BD-K01"; BD-K02 key "dev-kiosk-key-BD-K02"
--   Kiosk build trong compose dùng BD-K01 / BD-G01 (code/infra/.env.example: KIOSK_KEY, KIOSK_GATE_ID).
-- Khóa ký QR (core.signing_key) chưa seed: T42 sinh cặp khóa test và thêm public key.

INSERT INTO core.employee (id, employee_code, full_name) VALUES
    (100001, 'E001', 'Nguyễn Văn An'),
    (100002, 'G001', 'Trần Thị Bảo'),
    (100003, 'A001', 'Lê Văn Cường'),
    (100004, 'E002', 'Phạm Thị Dung'),
    (100005, 'E003', 'Hoàng Văn Em')
ON CONFLICT (id) DO NOTHING;

INSERT INTO core.employee (id, employee_code, full_name, status) VALUES
    (100900, 'E900', 'Võ Văn Thu Hồi', 'REVOKED')
ON CONFLICT (id) DO NOTHING;

INSERT INTO core.app_user (employee_id, password_hash) VALUES
    (100001, '{bcrypt}$2a$10$QJLzuGwUsHGuL8HnMM8Ef.reO4ew0evAXm7y9IM0S1aFfr3PPLeoe'),
    (100002, '{bcrypt}$2a$10$QJLzuGwUsHGuL8HnMM8Ef.reO4ew0evAXm7y9IM0S1aFfr3PPLeoe'),
    (100003, '{bcrypt}$2a$10$QJLzuGwUsHGuL8HnMM8Ef.reO4ew0evAXm7y9IM0S1aFfr3PPLeoe'),
    (100004, '{bcrypt}$2a$10$QJLzuGwUsHGuL8HnMM8Ef.reO4ew0evAXm7y9IM0S1aFfr3PPLeoe'),
    (100005, '{bcrypt}$2a$10$QJLzuGwUsHGuL8HnMM8Ef.reO4ew0evAXm7y9IM0S1aFfr3PPLeoe')
ON CONFLICT (employee_id) DO NOTHING;

INSERT INTO core.user_role (employee_id, role) VALUES
    (100001, 'EMPLOYEE'),
    (100002, 'GUARD'),
    (100003, 'ADMIN'),
    (100003, 'EMPLOYEE'),
    (100004, 'EMPLOYEE'),
    (100005, 'EMPLOYEE')
ON CONFLICT DO NOTHING;

-- core.kiosk là sổ gốc; edge.kiosk nhận bản sao qua ảnh chụp cấu hình, seed luôn để chạy được ngay.
INSERT INTO core.kiosk (id, gate_id, api_key_hash) VALUES
    ('BD-K01', 'BD-G01', 'c9a27214a6669c93eea6f27e7784964b77b9ea6cce480ca9ebe2a710ff870739'),
    ('BD-K02', 'BD-G02', 'e4dd656f44e181cc3a5009b6ec2ec97e7ea82c32c7f81185fee47c20f073b1e1')
ON CONFLICT (id) DO NOTHING;

INSERT INTO edge.kiosk (id, gate_id, api_key_hash) VALUES
    ('BD-K01', 'BD-G01', 'c9a27214a6669c93eea6f27e7784964b77b9ea6cce480ca9ebe2a710ff870739'),
    ('BD-K02', 'BD-G02', 'e4dd656f44e181cc3a5009b6ec2ec97e7ea82c32c7f81185fee47c20f073b1e1')
ON CONFLICT (id) DO NOTHING;
