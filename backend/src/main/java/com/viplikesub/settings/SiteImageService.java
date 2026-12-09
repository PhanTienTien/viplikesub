package com.viplikesub.settings;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.Optional;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.viplikesub.audit.AuditService;
import com.viplikesub.common.ApiException;
import com.viplikesub.common.Times;

/**
 * Ảnh admin tải lên, lưu trong bảng site_images (sao lưu DB là có ảnh). Hiện có 1 ảnh: mã QR tài khoản nhận tiền.
 * Loại ảnh nhận dạng theo NỘI DUNG file (chữ ký đầu file), không tin đuôi file hay Content-Type trình duyệt gửi:
 * chỉ PNG, JPEG, WebP, tối đa 1 MB. SVG (có thể chứa script) và mọi loại khác bị từ chối.
 */
@Service
public class SiteImageService {

	public static final String TOPUP_QR = "topup_qr";
	public static final int MAX_BYTES = 1024 * 1024;

	private static final byte[] PNG = { (byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A };
	private static final byte[] JPEG = { (byte) 0xFF, (byte) 0xD8, (byte) 0xFF };
	private static final byte[] RIFF = "RIFF".getBytes(StandardCharsets.US_ASCII);
	private static final byte[] WEBP = "WEBP".getBytes(StandardCharsets.US_ASCII);

	private final JdbcTemplate jdbc;
	private final AuditService audit;

	public SiteImageService(JdbcTemplate jdbc, AuditService audit) {
		this.jdbc = jdbc;
		this.audit = audit;
	}

	public record Image(String contentType, byte[] data, LocalDateTime updatedAt) {
	}

	/** Loại ảnh theo chữ ký đầu file; không phải PNG / JPEG / WebP thì rỗng. */
	static Optional<String> detect(byte[] data) {
		if (startsWith(data, PNG, 0)) {
			return Optional.of("image/png");
		}
		if (startsWith(data, JPEG, 0)) {
			return Optional.of("image/jpeg");
		}
		if (startsWith(data, RIFF, 0) && startsWith(data, WEBP, 8)) {
			return Optional.of("image/webp");
		}
		return Optional.empty();
	}

	private static boolean startsWith(byte[] data, byte[] sig, int offset) {
		return data.length >= offset + sig.length
				&& Arrays.equals(data, offset, offset + sig.length, sig, 0, sig.length);
	}

	@Transactional
	public Image put(String key, byte[] data, Long adminId) {
		if (data == null || data.length == 0) {
			throw ApiException.field("file", "Chọn ảnh để tải lên");
		}
		if (data.length > MAX_BYTES) {
			throw ApiException.field("file", "Ảnh tối đa 1 MB");
		}
		String type = detect(data)
				.orElseThrow(() -> ApiException.field("file", "Chỉ nhận ảnh PNG, JPEG hoặc WebP"));
		// Cắt về micro giây như cột DATETIME(6): phiên bản trả về khớp phiên bản đọc lại từ DB.
		LocalDateTime now = Times.now().truncatedTo(ChronoUnit.MICROS);
		boolean existed = find(key).isPresent();
		if (existed) {
			jdbc.update("update site_images set content_type = ?, data = ?, updated_by = ?, updated_at = ? where image_key = ?",
					type, data, adminId, now, key);
		} else {
			jdbc.update("insert into site_images (image_key, content_type, data, updated_by, updated_at) values (?, ?, ?, ?, ?)",
					key, type, data, adminId, now);
		}
		audit.record(adminId, existed ? "SITE_IMAGE_REPLACE" : "SITE_IMAGE_UPLOAD", "site_images", key, null,
				"type=" + type + ";bytes=" + data.length);
		return new Image(type, data, now);
	}

	@Transactional
	public boolean delete(String key, Long adminId) {
		boolean deleted = jdbc.update("delete from site_images where image_key = ?", key) == 1;
		if (deleted) {
			audit.record(adminId, "SITE_IMAGE_DELETE", "site_images", key, null, null);
		}
		return deleted;
	}

	@Transactional(readOnly = true)
	public Optional<Image> find(String key) {
		return jdbc.query("select content_type, data, updated_at from site_images where image_key = ?",
				(rs, i) -> new Image(rs.getString(1), rs.getBytes(2), rs.getObject(3, LocalDateTime.class)), key)
				.stream().findFirst();
	}

	/** Thời điểm cập nhật (không đọc dữ liệu ảnh), rỗng khi chưa có ảnh. */
	@Transactional(readOnly = true)
	public Optional<LocalDateTime> updatedAt(String key) {
		return jdbc.query("select updated_at from site_images where image_key = ?",
				(rs, i) -> rs.getObject(1, LocalDateTime.class), key).stream().findFirst();
	}
}
