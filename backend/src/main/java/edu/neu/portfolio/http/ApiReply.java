package edu.neu.portfolio.http;

import jakarta.servlet.http.HttpServletRequest;

public record ApiReply<T>(String code, String message, T data, String requestId) {
    public static <T> ApiReply<T> ok(HttpServletRequest request, T data) {
        return new ApiReply<>("OK", "成功", data, RequestIdFilter.id(request));
    }

    public static ApiReply<Void> error(HttpServletRequest request, ApiError error) {
        return new ApiReply<>(error.name(), error.message(), null, RequestIdFilter.id(request));
    }
}
