-- CP3: đơn hàng, hàng đợi gửi đối tác, hoàn tiền.

CREATE TABLE orders (
    id              BIGINT        NOT NULL AUTO_INCREMENT,
    user_id         BIGINT        NOT NULL,
    package_id      BIGINT        NOT NULL,
    -- Chụp lúc đặt để lịch sử không đổi khi admin sửa tên gói.
    product_name    VARCHAR(500)  NOT NULL,
    package_name    VARCHAR(500)  NOT NULL,
    link            VARCHAR(500)  NOT NULL,
    quantity        BIGINT        NOT NULL,
    unit_price      DECIMAL(18,4) NOT NULL,
    total           DECIMAL(18,2) NOT NULL,
    -- Ghi chú của khách: chỉ lưu nội bộ, KHÔNG BAO GIỜ gửi sang đối tác.
    note            VARCHAR(500)  NULL,
    status          VARCHAR(20)   NOT NULL,
    partner_charge  DECIMAL(18,6) NULL,
    start_count     BIGINT        NULL,
    remains         BIGINT        NULL,
    created_at      DATETIME(6)   NOT NULL,
    updated_at      DATETIME(6)   NOT NULL,
    CONSTRAINT pk_orders PRIMARY KEY (id),
    CONSTRAINT fk_orders_user FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT fk_orders_package FOREIGN KEY (package_id) REFERENCES packages (id),
    CONSTRAINT ck_orders_quantity CHECK (quantity > 0),
    CONSTRAINT ck_orders_total CHECK (total > 0)
);

CREATE INDEX ix_orders_user ON orders (user_id, id);
CREATE INDEX ix_orders_status ON orders (status, id);

CREATE TABLE partner_submissions (
    id                BIGINT        NOT NULL AUTO_INCREMENT,
    order_id          BIGINT        NOT NULL,
    state             VARCHAR(20)   NOT NULL,
    attempts          INT           NOT NULL DEFAULT 0,
    max_attempts      INT           NOT NULL DEFAULT 5,
    lease_owner       VARCHAR(64)   NULL,
    lease_until       DATETIME(6)   NULL,
    next_attempt_at   DATETIME(6)   NULL,
    partner_order_id  VARCHAR(64)   NULL,
    last_error        VARCHAR(1000) NULL,
    sync_failures     INT           NOT NULL DEFAULT 0,
    last_synced_at    DATETIME(6)   NULL,
    created_at        DATETIME(6)   NOT NULL,
    updated_at        DATETIME(6)   NOT NULL,
    CONSTRAINT pk_partner_submissions PRIMARY KEY (id),
    CONSTRAINT uq_partner_submissions_order UNIQUE (order_id),
    CONSTRAINT uq_partner_submissions_partner_order UNIQUE (partner_order_id),
    CONSTRAINT fk_partner_submissions_order FOREIGN KEY (order_id) REFERENCES orders (id)
);

CREATE INDEX ix_partner_submissions_state ON partner_submissions (state, next_attempt_at);

CREATE TABLE order_refunds (
    id          BIGINT        NOT NULL AUTO_INCREMENT,
    order_id    BIGINT        NOT NULL,
    amount      DECIMAL(18,2) NOT NULL,
    kind        VARCHAR(20)   NOT NULL,
    reason      VARCHAR(500)  NOT NULL,
    actor_id    BIGINT        NULL,
    created_at  DATETIME(6)   NOT NULL,
    CONSTRAINT pk_order_refunds PRIMARY KEY (id),
    -- Bảo đảm cứng: mỗi đơn hoàn tiền tối đa 1 lần.
    CONSTRAINT uq_order_refunds_order UNIQUE (order_id),
    CONSTRAINT fk_order_refunds_order FOREIGN KEY (order_id) REFERENCES orders (id),
    CONSTRAINT ck_order_refunds_amount CHECK (amount >= 0)
);

-- Sổ cái: mỗi đơn có tối đa 1 dòng trừ tiền và 1 dòng hoàn tiền (bảo vệ thêm ở tầng ví; NULL không bị ràng buộc).
CREATE UNIQUE INDEX uq_wallet_transactions_order_type ON wallet_transactions (order_id, type);

INSERT INTO settings (setting_key, setting_value) VALUES
    ('balance.warn_threshold', '200000'),
    ('balance.stop_threshold', '20000'),
    ('balance.max_age_minutes', '30');
