-- CP1: tài khoản, ví, nạp tiền, lịch sử thao tác, cài đặt.
-- Viết SQL trung tính để chạy được cả MySQL 8 và H2 (MODE=MySQL) trong test.

CREATE TABLE users (
    id             BIGINT       NOT NULL AUTO_INCREMENT,
    username       VARCHAR(30)  NOT NULL,
    email          VARCHAR(190) NOT NULL,
    password_hash  VARCHAR(100) NOT NULL,
    role           VARCHAR(20)  NOT NULL,
    tier           VARCHAR(20)  NOT NULL,
    locked         BOOLEAN      NOT NULL DEFAULT FALSE,
    token_version  INT          NOT NULL DEFAULT 0,
    created_at     DATETIME(6)  NOT NULL,
    CONSTRAINT pk_users PRIMARY KEY (id),
    CONSTRAINT uq_users_username UNIQUE (username),
    CONSTRAINT uq_users_email UNIQUE (email)
);

CREATE TABLE wallets (
    user_id     BIGINT        NOT NULL,
    balance     DECIMAL(18,2) NOT NULL DEFAULT 0,
    updated_at  DATETIME(6)   NOT NULL,
    CONSTRAINT pk_wallets PRIMARY KEY (user_id),
    CONSTRAINT fk_wallets_user FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT ck_wallets_balance CHECK (balance >= 0)
);

CREATE TABLE topup_requests (
    id           BIGINT        NOT NULL AUTO_INCREMENT,
    user_id      BIGINT        NOT NULL,
    code         VARCHAR(16)   NOT NULL,
    amount       DECIMAL(18,2) NOT NULL,
    status       VARCHAR(20)   NOT NULL,
    note         VARCHAR(500)  NULL,
    reviewed_by  BIGINT        NULL,
    reviewed_at  DATETIME(6)   NULL,
    created_at   DATETIME(6)   NOT NULL,
    CONSTRAINT pk_topup_requests PRIMARY KEY (id),
    CONSTRAINT uq_topup_requests_code UNIQUE (code),
    CONSTRAINT fk_topup_requests_user FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT fk_topup_requests_reviewer FOREIGN KEY (reviewed_by) REFERENCES users (id)
);

CREATE INDEX ix_topup_requests_status ON topup_requests (status, id);
CREATE INDEX ix_topup_requests_user ON topup_requests (user_id, id);

CREATE TABLE wallet_transactions (
    id             BIGINT        NOT NULL AUTO_INCREMENT,
    user_id        BIGINT        NOT NULL,
    type           VARCHAR(20)   NOT NULL,
    amount         DECIMAL(18,2) NOT NULL,
    balance_after  DECIMAL(18,2) NOT NULL,
    order_id       BIGINT        NULL,
    topup_id       BIGINT        NULL,
    reason         VARCHAR(500)  NOT NULL,
    actor_id       BIGINT        NULL,
    created_at     DATETIME(6)   NOT NULL,
    CONSTRAINT pk_wallet_transactions PRIMARY KEY (id),
    CONSTRAINT fk_wallet_transactions_user FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT fk_wallet_transactions_topup FOREIGN KEY (topup_id) REFERENCES topup_requests (id),
    -- Mỗi yêu cầu nạp chỉ được cộng tiền đúng 1 lần (bảo đảm cứng ở DB).
    CONSTRAINT uq_wallet_transactions_topup UNIQUE (topup_id)
);

CREATE INDEX ix_wallet_transactions_user ON wallet_transactions (user_id, id);

CREATE TABLE audit_log (
    id           BIGINT        NOT NULL AUTO_INCREMENT,
    actor_id     BIGINT        NULL,
    action       VARCHAR(50)   NOT NULL,
    target_type  VARCHAR(50)   NOT NULL,
    target_id    VARCHAR(64)   NOT NULL,
    reason       VARCHAR(500)  NULL,
    payload      TEXT          NULL,
    created_at   DATETIME(6)   NOT NULL,
    CONSTRAINT pk_audit_log PRIMARY KEY (id)
);

CREATE INDEX ix_audit_log_target ON audit_log (target_type, target_id);

CREATE TABLE settings (
    setting_key    VARCHAR(100)  NOT NULL,
    setting_value  VARCHAR(1000) NOT NULL,
    CONSTRAINT pk_settings PRIMARY KEY (setting_key)
);

INSERT INTO settings (setting_key, setting_value) VALUES
    ('topup.min', '10000'),
    ('topup.max', '50000000'),
    ('bank.name', ''),
    ('bank.account_number', ''),
    ('bank.account_name', '');
