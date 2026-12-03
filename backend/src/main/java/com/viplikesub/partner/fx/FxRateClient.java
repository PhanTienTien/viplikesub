package com.viplikesub.partner.fx;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import com.viplikesub.common.UrlPolicy;

/** Đọc giá BÁN USD của Vietcombank. Không gửi dữ liệu nào, không bao giờ chạy trong transaction. */
@Component
public class FxRateClient {

	private static final Pattern USD = Pattern.compile("<Exrate\\b[^>]*\\bCurrencyCode=\"USD\"[^>]*>");
	private static final Pattern SELL = Pattern.compile("\\bSell=\"([0-9,]+(?:\\.[0-9]{1,4})?)\"");

	private final FxProperties props;
	private final HttpClient http;

	public FxRateClient(FxProperties props, Environment env) {
		UrlPolicy.validate(props.baseUrl(), FxProperties.DEFAULT_BASE_URL, env.getActiveProfiles(), "partner.fx.base-url");
		this.props = props;
		this.http = HttpClient.newBuilder().connectTimeout(props.timeout())
				.followRedirects(HttpClient.Redirect.NEVER).build();
	}

	public static class FxException extends RuntimeException {
		public FxException(String message) {
			super(message);
		}
	}

	public BigDecimal usdSell() {
		if (TransactionSynchronizationManager.isActualTransactionActive()) {
			throw new IllegalStateException("Không được lấy tỷ giá bên trong transaction");
		}
		try {
			HttpResponse<String> r = http.send(
					HttpRequest.newBuilder(props.baseUrl()).timeout(props.timeout()).GET().build(),
					HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
			if (r.statusCode() != 200) {
				throw new FxException("Nguồn tỷ giá trả HTTP " + r.statusCode());
			}
			return parse(r.body());
		} catch (IOException e) {
			throw new FxException("Không kết nối được nguồn tỷ giá: " + e.getClass().getSimpleName());
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new FxException("Bị ngắt khi lấy tỷ giá");
		}
	}

	static BigDecimal parse(String xml) {
		Matcher row = USD.matcher(xml);
		if (row.find()) {
			Matcher sell = SELL.matcher(row.group());
			if (sell.find()) {
				return new BigDecimal(sell.group(1).replace(",", ""));
			}
		}
		throw new FxException("Không đọc được tỷ giá USD");
	}
}
