package com.viplikesub.common;

import java.util.LinkedHashMap;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

@RestControllerAdvice
public class GlobalExceptionHandler {

	private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

	@ExceptionHandler(ApiException.class)
	public ResponseEntity<ErrorBody> handleApi(ApiException e) {
		return ResponseEntity.status(e.getStatus()).body(new ErrorBody(e.getCode(), e.getMessage(), e.getFields()));
	}

	@ExceptionHandler(MethodArgumentNotValidException.class)
	public ResponseEntity<ErrorBody> handleValidation(MethodArgumentNotValidException e) {
		Map<String, String> fields = new LinkedHashMap<>();
		e.getBindingResult().getFieldErrors().forEach(fe -> fields.putIfAbsent(fe.getField(), fe.getDefaultMessage()));
		return ResponseEntity.badRequest().body(new ErrorBody("validation", "Dữ liệu không hợp lệ", fields));
	}

	@ExceptionHandler({ HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class,
			MissingServletRequestParameterException.class })
	public ResponseEntity<ErrorBody> handleBadInput(Exception e) {
		return ResponseEntity.badRequest().body(ErrorBody.of("bad_request", "Dữ liệu gửi lên không hợp lệ"));
	}

	@ExceptionHandler({ NoResourceFoundException.class, NoHandlerFoundException.class })
	public ResponseEntity<ErrorBody> handleNotFound(Exception e) {
		return ResponseEntity.status(HttpStatus.NOT_FOUND).body(ErrorBody.of("not_found", "Không tìm thấy"));
	}

	@ExceptionHandler(HttpRequestMethodNotSupportedException.class)
	public ResponseEntity<ErrorBody> handleMethod(HttpRequestMethodNotSupportedException e) {
		return ResponseEntity.status(HttpStatus.METHOD_NOT_ALLOWED)
				.body(ErrorBody.of("method_not_allowed", "Phương thức không được hỗ trợ"));
	}

	@ExceptionHandler(DataIntegrityViolationException.class)
	public ResponseEntity<ErrorBody> handleConflict(DataIntegrityViolationException e) {
		log.warn("Vi phạm ràng buộc dữ liệu: {}", e.getMostSpecificCause().getClass().getSimpleName());
		return ResponseEntity.status(HttpStatus.CONFLICT)
				.body(ErrorBody.of("conflict", "Dữ liệu vừa bị thay đổi, vui lòng thử lại"));
	}

	@ExceptionHandler(Exception.class)
	public ResponseEntity<ErrorBody> handleUnexpected(Exception e) {
		log.error("Lỗi không mong đợi", e);
		return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
				.body(ErrorBody.of("internal_error", "Hệ thống đang gặp sự cố, vui lòng thử lại sau"));
	}
}
