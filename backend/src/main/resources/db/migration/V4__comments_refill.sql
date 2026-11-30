-- CP4: bình luận cho dịch vụ Custom Comments, yêu cầu bảo hành (refill).

-- Danh sách bình luận (mỗi dòng 1 bình luận) — chỉ đơn Custom Comments. Đây là nội dung khách nhập RIÊNG để gửi đối tác,
-- khác với cột note (ghi chú riêng, không bao giờ gửi đi).
ALTER TABLE orders ADD COLUMN comments TEXT NULL;

CREATE TABLE refill_requests (
    id                 BIGINT        NOT NULL AUTO_INCREMENT,
    order_id           BIGINT        NOT NULL,
    user_id            BIGINT        NOT NULL,
    state              VARCHAR(20)   NOT NULL,
    partner_refill_id  VARCHAR(64)   NULL,
    partner_status     VARCHAR(100)  NULL,
    error              VARCHAR(1000) NULL,
    created_at         DATETIME(6)   NOT NULL,
    updated_at         DATETIME(6)   NOT NULL,
    last_synced_at     DATETIME(6)   NULL,
    CONSTRAINT pk_refill_requests PRIMARY KEY (id),
    CONSTRAINT fk_refill_requests_order FOREIGN KEY (order_id) REFERENCES orders (id),
    CONSTRAINT fk_refill_requests_user FOREIGN KEY (user_id) REFERENCES users (id)
);

CREATE INDEX ix_refill_requests_order ON refill_requests (order_id, id);
CREATE INDEX ix_refill_requests_state ON refill_requests (state, id);
