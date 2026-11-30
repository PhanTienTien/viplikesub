-- CP5: gửi cảnh báo Telegram, cài đặt website.

ALTER TABLE alerts ADD COLUMN send_attempts INT NOT NULL DEFAULT 0;
ALTER TABLE alerts ADD COLUMN send_error VARCHAR(500) NULL;
-- true = không gửi (mức INFO hoặc đã thử quá số lần cho phép).
ALTER TABLE alerts ADD COLUMN skipped BOOLEAN NOT NULL DEFAULT FALSE;

INSERT INTO settings (setting_key, setting_value) VALUES
    ('site.name', 'viplikesub'),
    ('site.contact_phone', ''),
    ('site.contact_zalo', ''),
    ('site.contact_email', ''),
    ('site.support_url', ''),
    ('catalog.default_margin', '30');
