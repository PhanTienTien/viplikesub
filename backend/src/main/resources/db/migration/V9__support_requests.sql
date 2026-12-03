-- Trang Hỗ trợ: khách nhờ xem xét đơn chưa thành công. Không đụng ví, không đổi trạng thái đơn, không gửi sang đối tác.
CREATE TABLE support_requests (
    id             BIGINT       NOT NULL AUTO_INCREMENT,
    order_id       BIGINT       NOT NULL,
    user_id        BIGINT       NOT NULL,
    state          VARCHAR(20)  NOT NULL,
    message        VARCHAR(500) NOT NULL,
    reply          VARCHAR(500) NULL,
    resolved_by    BIGINT       NULL,
    -- = order_id khi đang mở, NULL khi đã đóng: mỗi đơn có tối đa 1 yêu cầu đang mở (NULL không bị ràng buộc).
    open_order_id  BIGINT       NULL,
    created_at     DATETIME(6)  NOT NULL,
    resolved_at    DATETIME(6)  NULL,
    CONSTRAINT pk_support_requests PRIMARY KEY (id),
    CONSTRAINT uq_support_requests_open UNIQUE (open_order_id),
    CONSTRAINT fk_support_requests_order FOREIGN KEY (order_id) REFERENCES orders (id),
    CONSTRAINT fk_support_requests_user FOREIGN KEY (user_id) REFERENCES users (id)
);

CREATE INDEX ix_support_requests_order ON support_requests (order_id, id);
CREATE INDEX ix_support_requests_state ON support_requests (state, id);

-- Trạng thái gốc smm17 trả về lần gần nhất (chỉ admin xem). Đơn kết thúc trước V9 không có.
ALTER TABLE partner_submissions ADD COLUMN partner_status VARCHAR(100) NULL;
ALTER TABLE partner_submissions ADD COLUMN partner_status_at DATETIME(6) NULL;
