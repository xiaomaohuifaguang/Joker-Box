package com.cat.common.opensearch.exception;

/**
 * OpenSearch 访问或序列化失败时抛出的非受检异常
 */
public class OpenSearchException extends RuntimeException {

    public OpenSearchException(String message) {
        super(message);
    }

    public OpenSearchException(String message, Throwable cause) {
        super(message, cause);
    }

}
