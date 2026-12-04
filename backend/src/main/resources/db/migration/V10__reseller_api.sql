-- API cho bên khác (chuẩn SMM v2). Mặc định TẮT toàn bộ; từng khách phải được admin cấp quyền.
ALTER TABLE users ADD COLUMN api_allowed BOOLEAN NOT NULL DEFAULT FALSE;

-- Chỉ lưu mã băm SHA-256 của key; mỗi khách 1 key, tạo lại thì key cũ mất hiệu lực.
CREATE TABLE api_keys (
    id          BIGINT      NOT NULL AUTO_INCREMENT,
    user_id     BIGINT      NOT NULL,
    key_hash    VARCHAR(64) NOT NULL,
    hint        VARCHAR(8)  NOT NULL,
    created_at  DATETIME(6) NOT NULL,
    CONSTRAINT pk_api_keys PRIMARY KEY (id),
    CONSTRAINT uq_api_keys_user UNIQUE (user_id),
    CONSTRAINT uq_api_keys_hash UNIQUE (key_hash),
    CONSTRAINT fk_api_keys_user FOREIGN KEY (user_id) REFERENCES users (id)
);

-- SHA-256 của request_id (băm để phân biệt hoa / thường trên mọi collation). Cùng khách + cùng mã = cùng 1 đơn.
ALTER TABLE orders ADD COLUMN api_request_hash VARCHAR(64) NULL;
ALTER TABLE orders ADD CONSTRAINT uq_orders_api_request UNIQUE (user_id, api_request_hash);

INSERT INTO settings (setting_key, setting_value) VALUES ('api.enabled', '0');
