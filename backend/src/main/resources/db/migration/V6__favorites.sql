-- Gói yêu thích của khách (ngôi sao ở trang Dịch vụ). Khoá chính (user, gói): một gói chỉ được đánh sao 1 lần.
CREATE TABLE favorite_packages (
    user_id     BIGINT    NOT NULL,
    package_id  BIGINT    NOT NULL,
    created_at  DATETIME(6) NOT NULL,
    PRIMARY KEY (user_id, package_id),
    CONSTRAINT fk_favorite_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT fk_favorite_package FOREIGN KEY (package_id) REFERENCES packages (id) ON DELETE CASCADE
);

CREATE INDEX idx_favorite_package ON favorite_packages (package_id);
