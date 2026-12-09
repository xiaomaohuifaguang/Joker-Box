package com.cat.common.exception;

import com.cat.common.model.response.HttpResultStatus;
import lombok.Getter;

/**
 * 基础业务异常
 */
@Getter
public class BaseBusinessException extends RuntimeException {

    private final long code;

    public BaseBusinessException(String message) {
        this(HttpResultStatus.ERROR.code(), message);
    }

    public BaseBusinessException(String message, Throwable cause) {
        super(message, cause);
        this.code = HttpResultStatus.ERROR.code();
    }

    public BaseBusinessException(long code, String message) {
        super(message);
        this.code = code;
    }

    public BaseBusinessException(HttpResultStatus status) {
        super(status.msg());
        this.code = status.code();
    }

    public BaseBusinessException(HttpResultStatus status, String message) {
        super(message);
        this.code = status.code();
    }

}
