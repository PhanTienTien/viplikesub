-- CP2: bản chụp danh mục smm17, danh mục web, sản phẩm, gói, giá theo cấp, cảnh báo.

CREATE TABLE partner_services (
    service_id     VARCHAR(32)   NOT NULL,
    name           VARCHAR(500)  NOT NULL,
    type           VARCHAR(50)   NOT NULL,
    category       VARCHAR(255)  NOT NULL,
    -- Giá vốn smm17. GIẢ ĐỊNH: VNĐ / 1000 đơn vị (xác nhận ở CP7).
    rate           DECIMAL(18,6) NOT NULL,
    min_qty        BIGINT        NOT NULL,
    max_qty        BIGINT        NOT NULL,
    refill         BOOLEAN       NOT NULL,
    present        BOOLEAN       NOT NULL,
    first_seen_at  DATETIME(6)   NOT NULL,
    last_seen_at   DATETIME(6)   NOT NULL,
    updated_at     DATETIME(6)   NOT NULL,
    CONSTRAINT pk_partner_services PRIMARY KEY (service_id)
);

CREATE INDEX ix_partner_services_category ON partner_services (category);

CREATE TABLE partner_catalog_runs (
    id             BIGINT        NOT NULL AUTO_INCREMENT,
    trigger_type   VARCHAR(20)   NOT NULL,
    started_at     DATETIME(6)   NOT NULL,
    finished_at    DATETIME(6)   NULL,
    outcome        VARCHAR(20)   NOT NULL,
    service_count  INT           NOT NULL DEFAULT 0,
    removed_count  INT           NOT NULL DEFAULT 0,
    stopped_count  INT           NOT NULL DEFAULT 0,
    error          VARCHAR(1000) NULL,
    CONSTRAINT pk_partner_catalog_runs PRIMARY KEY (id)
);

CREATE TABLE web_categories (
    id          BIGINT       NOT NULL AUTO_INCREMENT,
    platform    VARCHAR(50)  NOT NULL,
    name        VARCHAR(200) NOT NULL,
    sort_order  INT          NOT NULL DEFAULT 0,
    visible     BOOLEAN      NOT NULL DEFAULT TRUE,
    CONSTRAINT pk_web_categories PRIMARY KEY (id)
);

CREATE TABLE products (
    id           BIGINT        NOT NULL AUTO_INCREMENT,
    category_id  BIGINT        NOT NULL,
    name         VARCHAR(500)  NOT NULL,
    description  VARCHAR(2000) NULL,
    visible      BOOLEAN       NOT NULL DEFAULT TRUE,
    created_at   DATETIME(6)   NOT NULL,
    CONSTRAINT pk_products PRIMARY KEY (id),
    CONSTRAINT fk_products_category FOREIGN KEY (category_id) REFERENCES web_categories (id)
);

CREATE TABLE packages (
    id                  BIGINT        NOT NULL AUTO_INCREMENT,
    product_id          BIGINT        NOT NULL,
    name                VARCHAR(500)  NOT NULL,
    partner_service_id  VARCHAR(32)   NOT NULL,
    partner_type        VARCHAR(50)   NOT NULL,
    -- Giá bán THEO ĐƠN VỊ (nhiều dịch vụ < 1đ / lượt).
    unit_price          DECIMAL(18,4) NOT NULL,
    min_qty             BIGINT        NOT NULL,
    max_qty             BIGINT        NOT NULL,
    refill_enabled      BOOLEAN       NOT NULL,
    status              VARCHAR(20)   NOT NULL,
    stop_reason         VARCHAR(500)  NULL,
    sort_order          INT           NOT NULL DEFAULT 0,
    created_at          DATETIME(6)   NOT NULL,
    CONSTRAINT pk_packages PRIMARY KEY (id),
    CONSTRAINT fk_packages_product FOREIGN KEY (product_id) REFERENCES products (id),
    CONSTRAINT fk_packages_partner_service FOREIGN KEY (partner_service_id) REFERENCES partner_services (service_id),
    CONSTRAINT ck_packages_price CHECK (unit_price > 0),
    CONSTRAINT ck_packages_qty CHECK (min_qty > 0 AND max_qty >= min_qty)
);

CREATE INDEX ix_packages_status ON packages (status);
CREATE INDEX ix_packages_partner_service ON packages (partner_service_id);

CREATE TABLE package_tier_prices (
    package_id  BIGINT        NOT NULL,
    tier        VARCHAR(20)   NOT NULL,
    unit_price  DECIMAL(18,4) NOT NULL,
    CONSTRAINT pk_package_tier_prices PRIMARY KEY (package_id, tier),
    CONSTRAINT fk_package_tier_prices_package FOREIGN KEY (package_id) REFERENCES packages (id),
    CONSTRAINT ck_package_tier_prices_price CHECK (unit_price > 0)
);

CREATE TABLE alerts (
    id          BIGINT        NOT NULL AUTO_INCREMENT,
    level       VARCHAR(20)   NOT NULL,
    code        VARCHAR(50)   NOT NULL,
    message     VARCHAR(1000) NOT NULL,
    created_at  DATETIME(6)   NOT NULL,
    sent_at     DATETIME(6)   NULL,
    CONSTRAINT pk_alerts PRIMARY KEY (id)
);

CREATE INDEX ix_alerts_unsent ON alerts (sent_at, id);
