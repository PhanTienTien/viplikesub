-- Các lần admin nạp tiền vào smm17: số VNĐ đã trả, số USD nhận được, tỷ giá = VNĐ / USD (làm tròn LÊN 0,01đ).
-- Lần nạp gần nhất là tỷ giá tính giá vốn và quy số dư đối tác ra VNĐ; chưa có lần nạp thì dùng Vietcombank × 1,01.
-- Chỉ thêm, không sửa, không xoá (ghi sai thì ghi lần mới kèm ghi chú).
CREATE TABLE partner_topups (
    id          BIGINT        NOT NULL AUTO_INCREMENT,
    vnd_amount  DECIMAL(18,2) NOT NULL,
    usd_amount  DECIMAL(18,6) NOT NULL,
    rate        DECIMAL(18,2) NOT NULL,
    note        VARCHAR(500)  NOT NULL,
    created_by  BIGINT        NOT NULL,
    created_at  DATETIME(6)   NOT NULL,
    CONSTRAINT pk_partner_topups PRIMARY KEY (id),
    CONSTRAINT fk_partner_topups_user FOREIGN KEY (created_by) REFERENCES users (id),
    CONSTRAINT ck_partner_topups_positive CHECK (vnd_amount > 0 AND usd_amount > 0 AND rate > 0)
);
