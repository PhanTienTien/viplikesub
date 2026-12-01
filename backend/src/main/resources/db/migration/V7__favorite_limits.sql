-- Giới hạn gói yêu thích theo số dư ví: tối đa = số gói miễn phí + làm_tròn_xuống(số dư / số tiền mỗi gói), trần 500.
-- Mặc định: 3 gói miễn phí (ví trống vẫn dùng được) + mỗi 50.000đ trong ví thêm 1 gói (500.000đ → 3 + 10 = 13 gói).
-- Admin sửa trong Cài đặt.
INSERT INTO settings (setting_key, setting_value) VALUES
    ('favorites.amount_per_slot', '50000'),
    ('favorites.free_slots', '3');
