-- V1 baseline: một PostgreSQL, hai schema.
--   core: dữ liệu trung tâm, là nguồn gốc (nhân viên, tài khoản, khóa ký, sổ kiosk, sổ chấm công, audit).
--   edge: dữ liệu của edge nhà máy (bản sao cấu hình từ core, claim mã đã quét, sự kiện nhận từ kiosk, outbox).
-- Code vai edge không đọc/ghi bảng core và ngược lại. Hai chiều trao đổi đều qua RabbitMQ (ADR-07):
--   edge -> core: sự kiện chấm công (outbox).
--   core -> edge: ảnh chụp cấu hình (public key, kiosk, nhân viên bị thu hồi), xem module edgesync.

CREATE SCHEMA IF NOT EXISTS core;
CREATE SCHEMA IF NOT EXISTS edge;

-- ============================================================ core

CREATE TABLE core.employee (
    id             BIGINT       PRIMARY KEY,                      -- employeeId trong QR (u32)
    employee_code  VARCHAR(32)  NOT NULL UNIQUE,                  -- mã NV dùng để đăng nhập
    full_name      VARCHAR(200) NOT NULL,
    status         VARCHAR(16)  NOT NULL DEFAULT 'ACTIVE',
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT employee_id_u32 CHECK (id BETWEEN 1 AND 4294967295),
    CONSTRAINT employee_status CHECK (status IN ('ACTIVE', 'REVOKED'))
);

CREATE TABLE core.app_user (
    employee_id    BIGINT       PRIMARY KEY REFERENCES core.employee (id),
    password_hash  VARCHAR(100) NOT NULL,                         -- {bcrypt}..., DelegatingPasswordEncoder
    enabled        BOOLEAN      NOT NULL DEFAULT TRUE,
    updated_at     TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE TABLE core.user_role (
    employee_id    BIGINT       NOT NULL REFERENCES core.app_user (employee_id) ON DELETE CASCADE,
    role           VARCHAR(16)  NOT NULL,
    PRIMARY KEY (employee_id, role),
    CONSTRAINT user_role_value CHECK (role IN ('EMPLOYEE', 'GUARD', 'ADMIN'))
);

-- Chỉ public key + metadata. Khóa riêng nằm ở file PKCS#8 của core, KHÔNG lưu trong DB.
CREATE TABLE core.signing_key (
    key_version    INTEGER      PRIMARY KEY,
    alg            VARCHAR(16)  NOT NULL DEFAULT 'Ed25519',
    public_key     BYTEA        NOT NULL,                         -- 32 byte Ed25519 thô
    status         VARCHAR(16)  NOT NULL,
    not_before     TIMESTAMPTZ  NOT NULL,
    not_after      TIMESTAMPTZ  NOT NULL,
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT signing_key_version_u16 CHECK (key_version BETWEEN 0 AND 65535),
    CONSTRAINT signing_key_alg CHECK (alg = 'Ed25519'),
    CONSTRAINT signing_key_length CHECK (octet_length(public_key) = 32),
    CONSTRAINT signing_key_status CHECK (status IN ('ACTIVE', 'RETIRED', 'REVOKED')),
    CONSTRAINT signing_key_window CHECK (not_after > not_before)
);

-- Sổ kiosk gốc. Admin thu hồi ở đây; edge nhận bản sao (edge.kiosk) qua ảnh chụp cấu hình.
CREATE TABLE core.kiosk (
    id             VARCHAR(64)  PRIMARY KEY,                      -- ví dụ BD-K01
    gate_id        VARCHAR(64)  NOT NULL,
    api_key_hash   CHAR(64)     NOT NULL UNIQUE,                  -- SHA-256 hex của X-Kiosk-Key
    status         VARCHAR(16)  NOT NULL DEFAULT 'ACTIVE',
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    revoked_at     TIMESTAMPTZ,
    CONSTRAINT core_kiosk_status CHECK (status IN ('ACTIVE', 'REVOKED'))
);

-- Số phiên bản tăng dần cho mỗi ảnh chụp cấu hình gửi xuống edge.
CREATE SEQUENCE core.edge_config_version;

-- Epoch của chuỗi version trên (1 dòng). Tạo lại database core thì sequence chạy lại từ 1 nhưng epoch
-- cũng đổi, nên edge biết version nhỏ hơn vẫn là bản mới (edge áp khi epoch khác bản đang giữ).
CREATE TABLE core.edge_config_epoch (
    id     SMALLINT  PRIMARY KEY DEFAULT 1 CHECK (id = 1),
    epoch  UUID      NOT NULL DEFAULT gen_random_uuid()
);
INSERT INTO core.edge_config_epoch DEFAULT VALUES;

-- Sổ chấm công trung tâm. Consumer RabbitMQ ghi bằng ON CONFLICT (event_id) DO NOTHING.
CREATE TABLE core.attendance_event (
    event_id          UUID         PRIMARY KEY,
    gate_id           VARCHAR(64)  NOT NULL,
    kiosk_id          VARCHAR(64),                                -- edge suy ra từ API key
    employee_id       BIGINT       NOT NULL,
    direction         VARCHAR(3)   NOT NULL,
    scanned_at        TIMESTAMPTZ  NOT NULL,                      -- đồng hồ kiosk
    code              VARCHAR(114) NOT NULL,                      -- chuỗi QR v1 đã quét (docs/api/qr-format.md)
    qr_time_step      BIGINT       NOT NULL,
    key_version       INTEGER      NOT NULL,
    nonce             VARCHAR(16)  NOT NULL,
    result            VARCHAR(8)   NOT NULL,
    deny_reason       VARCHAR(64),
    recorded_offline  BOOLEAN      NOT NULL,
    received_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT attendance_event_employee_u32 CHECK (employee_id BETWEEN 1 AND 4294967295),
    CONSTRAINT attendance_event_direction CHECK (direction IN ('IN', 'OUT')),
    CONSTRAINT attendance_event_result CHECK (result IN ('GRANTED', 'DENIED')),
    CONSTRAINT attendance_event_deny CHECK ((result = 'GRANTED') = (deny_reason IS NULL))
);
CREATE INDEX attendance_event_employee_time ON core.attendance_event (employee_id, scanned_at);

-- Chỉ ghi thêm (ADR-09).
CREATE TABLE core.audit_log (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    occurred_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    actor        VARCHAR(64)  NOT NULL,
    action       VARCHAR(64)  NOT NULL,
    target       VARCHAR(128),
    detail       JSONB        NOT NULL DEFAULT '{}'::jsonb
);
CREATE INDEX audit_log_occurred_at ON core.audit_log (occurred_at);

-- ============================================================ edge

-- Phiên bản ảnh chụp cấu hình edge đang giữ (1 dòng). Áp ảnh chụp mới khi epoch khác bản đang giữ
-- hoặc cùng epoch mà version lớn hơn; còn lại (cũ hơn hoặc trùng) thì bỏ qua.
CREATE TABLE edge.config_state (
    id           SMALLINT     PRIMARY KEY DEFAULT 1,
    epoch        UUID         NOT NULL,                           -- core.edge_config_epoch lúc tạo ảnh chụp
    version      BIGINT       NOT NULL,
    issued_at    TIMESTAMPTZ  NOT NULL,                           -- giờ core tạo ảnh chụp
    applied_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT config_state_single_row CHECK (id = 1)
);

-- Bản sao core.kiosk. Chỉ upsert, không xóa (scan_claim/edge_event tham chiếu tới); kiosk không còn
-- trong ảnh chụp thì chuyển REVOKED. Kiosk cũ bị kiosk khác (id mới) lấy mất api_key_hash thì đổi hash
-- của nó thành 'revoked:' || id để UNIQUE không chặn; giá trị này không bao giờ khớp SHA-256 hex.
CREATE TABLE edge.kiosk (
    id             VARCHAR(64)  PRIMARY KEY,
    gate_id        VARCHAR(64)  NOT NULL,
    api_key_hash   VARCHAR(72)  NOT NULL UNIQUE,                  -- SHA-256 hex, hoặc 'revoked:' || id
    status         VARCHAR(16)  NOT NULL DEFAULT 'ACTIVE',
    synced_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT kiosk_status CHECK (status IN ('ACTIVE', 'REVOKED')),
    CONSTRAINT kiosk_api_key_hash CHECK (api_key_hash ~ '^[0-9a-f]{64}$' OR api_key_hash = 'revoked:' || id)
);

-- Bản sao public key từ core.signing_key; GET /api/kiosk/keys đọc bảng này.
CREATE TABLE edge.public_key (
    key_version    INTEGER      PRIMARY KEY,
    alg            VARCHAR(16)  NOT NULL,
    public_key     BYTEA        NOT NULL,
    status         VARCHAR(16)  NOT NULL,
    not_before     TIMESTAMPTZ  NOT NULL,
    not_after      TIMESTAMPTZ  NOT NULL,
    CONSTRAINT public_key_length CHECK (octet_length(public_key) = 32),
    CONSTRAINT public_key_status CHECK (status IN ('ACTIVE', 'RETIRED', 'REVOKED'))
);

-- Bản sao nhân viên bị thu hồi; GET /api/kiosk/revocations đọc bảng này. Thay toàn bộ mỗi ảnh chụp.
CREATE TABLE edge.revoked_employee (
    employee_id  BIGINT  PRIMARY KEY
);

-- Một mã QR chỉ được claim một lần, khóa (employee_id, time_step, nonce). Gửi lại cùng event_id -> 201
-- trả claim cũ (kiosk thử lại); event_id khác -> 409 code-already-used, kể cả từ cùng kiosk.
CREATE TABLE edge.scan_claim (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    event_id     UUID         NOT NULL,                           -- eventId kiosk gửi kèm lần claim đầu
    employee_id  BIGINT       NOT NULL,
    time_step    BIGINT       NOT NULL,
    nonce        VARCHAR(16)  NOT NULL,
    key_version  INTEGER      NOT NULL,
    kiosk_id     VARCHAR(64)  NOT NULL REFERENCES edge.kiosk (id),
    gate_id      VARCHAR(64)  NOT NULL,
    claimed_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT scan_claim_once UNIQUE (employee_id, time_step, nonce)
);
CREATE INDEX scan_claim_claimed_at ON edge.scan_claim (claimed_at);   -- dọn claim cũ

-- Sự kiện edge nhận từ kiosk; cùng giao dịch với dòng outbox bên dưới.
CREATE TABLE edge.edge_event (
    id                BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    event_id          UUID         NOT NULL UNIQUE,
    kiosk_id          VARCHAR(64)  NOT NULL REFERENCES edge.kiosk (id),
    gate_id           VARCHAR(64)  NOT NULL,
    employee_id       BIGINT       NOT NULL,
    direction         VARCHAR(3)   NOT NULL,
    scanned_at        TIMESTAMPTZ  NOT NULL,
    code              VARCHAR(114) NOT NULL,                      -- chuỗi QR v1 đã quét
    qr_time_step      BIGINT       NOT NULL,
    key_version       INTEGER      NOT NULL,
    nonce             VARCHAR(16)  NOT NULL,
    result            VARCHAR(8)   NOT NULL,
    deny_reason       VARCHAR(64),
    recorded_offline  BOOLEAN      NOT NULL,
    received_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT edge_event_employee_u32 CHECK (employee_id BETWEEN 1 AND 4294967295),
    CONSTRAINT edge_event_direction CHECK (direction IN ('IN', 'OUT')),
    CONSTRAINT edge_event_result CHECK (result IN ('GRANTED', 'DENIED')),
    CONSTRAINT edge_event_deny CHECK ((result = 'GRANTED') = (deny_reason IS NULL))
);

-- Transactional outbox (ADR-07): relay đọc dòng published_at IS NULL, publish có confirm rồi mới đánh dấu.
CREATE TABLE edge.outbox (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    event_id      UUID         NOT NULL UNIQUE REFERENCES edge.edge_event (event_id),
    payload       JSONB        NOT NULL,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    published_at  TIMESTAMPTZ
);
CREATE INDEX outbox_pending ON edge.outbox (id) WHERE published_at IS NULL;
