-- Lịch sử đăng nhập thành công (và lần đăng ký) để khách / admin theo dõi tài khoản. Giữ 90 ngày, job đêm tự xoá.
-- Không lưu mật khẩu hay token.
CREATE TABLE login_history (
    id          BIGINT       NOT NULL AUTO_INCREMENT,
    user_id     BIGINT       NOT NULL,
    kind        VARCHAR(20)  NOT NULL,
    ip          VARCHAR(45)  NULL,
    device      VARCHAR(100) NOT NULL,
    user_agent  VARCHAR(255) NULL,
    created_at  DATETIME(6)  NOT NULL,
    CONSTRAINT pk_login_history PRIMARY KEY (id),
    CONSTRAINT fk_login_history_user FOREIGN KEY (user_id) REFERENCES users (id)
);

CREATE INDEX ix_login_history_user ON login_history (user_id, id);
CREATE INDEX ix_login_history_created ON login_history (created_at);
