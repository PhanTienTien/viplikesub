-- Tiền tệ của smm17 (xác nhận ở CP7: API trả USD). Đối tác trả tiền tệ khác giá trị này thì ngừng nhận đơn.
-- Không đặt sẵn tỷ giá: chưa có tỷ giá thì không nhập dịch vụ, không bật bán, không nhận đơn.
INSERT INTO settings (setting_key, setting_value) VALUES ('partner.currency', 'USD');
