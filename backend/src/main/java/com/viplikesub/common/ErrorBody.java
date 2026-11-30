package com.viplikesub.common;

import java.util.Map;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_EMPTY)
public record ErrorBody(String error, String message, Map<String, String> fields) {

	public static ErrorBody of(String error, String message) {
		return new ErrorBody(error, message, Map.of());
	}
}
