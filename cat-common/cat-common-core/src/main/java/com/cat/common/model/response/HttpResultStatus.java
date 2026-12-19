package com.cat.common.model.response;

/**
 * 通用响应状态码
 */
public enum HttpResultStatus {

    SUCCESS(200, "请求成功"),
    ERROR(-1, "请求失败"),
    BAD_REQUEST(400, "请求参数错误"),
    UNAUTHORIZED(401, "鉴权失败"),
    FORBIDDEN(403, "权限不足"),
    NOT_FOUND(404, "请求不存在"),
    METHOD_NOT_ALLOWED(405, "请求方法不支持"),
    TOO_MANY_REQUESTS(429, "请求过于频繁，请稍后再试"),
    INTERNAL_ERROR(500, "系统内部错误");

    private final long code;
    private final String msg;

    HttpResultStatus(long code, String msg) {
        this.code = code;
        this.msg = msg;
    }

    public long code() {
        return this.code;
    }

    public String msg() {
        return this.msg;
    }

}
