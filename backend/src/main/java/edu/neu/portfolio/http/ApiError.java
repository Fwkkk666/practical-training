package edu.neu.portfolio.http;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;

public enum ApiError {
    BAD_REQUEST(400, "请求内容无效"),
    UNAUTHENTICATED(401, "请先登录"),
    BAD_CREDENTIALS(401, "用户名或密码错误"),
    FORBIDDEN(403, "没有访问权限"),
    INVALID_CSRF(403, "安全令牌失效，请重试"),
    NOT_FOUND(404, "资源不存在"),
    METHOD_NOT_ALLOWED(405, "请求方法不受支持"),
    CONFLICT(409, "请求与当前数据状态冲突"),
    UNSUPPORTED_MEDIA_TYPE(415, "请求格式不受支持"),
    INTERNAL_ERROR(500, "服务处理失败"),
    DATABASE_UNAVAILABLE(503, "数据库暂不可用");

    private final int status;
    private final String message;

    ApiError(int status, String message) {
        this.status = status;
        this.message = message;
    }

    public int status() { return status; }
    public String message() { return message; }

    public ResponseEntity<ApiReply<Void>> response(HttpServletRequest request) {
        return ResponseEntity.status(status).body(ApiReply.error(request, this));
    }

    static ApiError forStatus(int status) {
        for (var error : values()) {
            if (error.status == status) return error;
        }
        return status < 500 ? BAD_REQUEST : INTERNAL_ERROR;
    }
}
