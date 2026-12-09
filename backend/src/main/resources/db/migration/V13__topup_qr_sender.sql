-- Ảnh do admin tải lên (hiện có: mã QR tài khoản nhận tiền, khoá 'topup_qr'). Lưu trong DB để sao lưu DB là có ảnh.
-- Server tự nhận dạng PNG / JPEG / WebP theo nội dung file, tối đa 1 MB; không nhận SVG.
CREATE TABLE site_images (
    image_key     VARCHAR(50)  NOT NULL,
    content_type  VARCHAR(50)  NOT NULL,
    data          MEDIUMBLOB   NOT NULL,
    updated_by    BIGINT       NULL,
    updated_at    DATETIME(6)  NOT NULL,
    CONSTRAINT pk_site_images PRIMARY KEY (image_key),
    CONSTRAINT fk_site_images_user FOREIGN KEY (updated_by) REFERENCES users (id)
);

-- Tên tài khoản chuyển (bắt buộc với yêu cầu mới) + ngân hàng chuyển (tuỳ chọn) để admin đối chiếu sao kê.
-- Yêu cầu nạp cũ để trống.
ALTER TABLE topup_requests ADD COLUMN sender_name VARCHAR(100) NULL;
ALTER TABLE topup_requests ADD COLUMN sender_bank VARCHAR(100) NULL;

-- Thông tin người chuyển khách chọn "Lưu cho lần sau".
ALTER TABLE users ADD COLUMN topup_sender_name VARCHAR(100) NULL;
ALTER TABLE users ADD COLUMN topup_sender_bank VARCHAR(100) NULL;

-- Lưu ý nạp tiền admin tự viết (VD thời gian cộng tiền, Zalo hỗ trợ); khách thấy trên trang Ví.
INSERT INTO settings (setting_key, setting_value) VALUES ('topup.notice', '');
