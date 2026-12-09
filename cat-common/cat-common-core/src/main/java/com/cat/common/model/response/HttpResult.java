package com.cat.common.model.response;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.experimental.Accessors;

import java.io.Serializable;

/**
 * 统一响应体
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
@Accessors(chain = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
@Schema(description = "统一响应体")
public class HttpResult<T> implements Serializable {

    @Schema(description = "状态码（200 表示成功）", example = "200")
    private long code = HttpResultStatus.SUCCESS.code();

    @Schema(description = "响应数据")
    private T data;

    @Schema(description = "响应消息", example = "请求成功")
    private String msg = HttpResultStatus.SUCCESS.msg();

    @Schema(description = "响应时间戳（毫秒）")
    private long timestamp = System.currentTimeMillis();

    @JsonIgnore
    @Schema(hidden = true)
    public boolean isSuccess() {
        return HttpResultStatus.SUCCESS.code() == this.code;
    }

    public static <T> HttpResult<T> back() {
        return back(HttpResultStatus.SUCCESS);
    }

    public static <T> HttpResult<T> back(T data) {
        return back(HttpResultStatus.SUCCESS, data);
    }

    public static <T> HttpResult<T> back(HttpResultStatus status) {
        return new HttpResult<T>().setCode(status.code()).setMsg(status.msg());
    }

    public static <T> HttpResult<T> back(HttpResultStatus status, T data) {
        return back(status.code(), data, status.msg());
    }

    public static <T> HttpResult<T> back(HttpResultStatus status, T data, String msg) {
        return back(status.code(), data, msg);
    }

    public static <T> HttpResult<T> back(long code, T data, String msg) {
        return new HttpResult<T>().setCode(code).setData(data).setMsg(msg);
    }

}
