package com.cat.common.rocketmq.exception;

/**
 * RocketMQ 消息发送或反序列化异常
 */
public class RocketMqException extends RuntimeException {

    public RocketMqException(String message) {
        super(message);
    }

    public RocketMqException(String message, Throwable cause) {
        super(message, cause);
    }

}
