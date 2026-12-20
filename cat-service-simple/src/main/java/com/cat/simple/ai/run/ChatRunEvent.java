package com.cat.simple.ai.run;

/**
 * 写入 Redis Stream（{@code ai:chat:run:stream:{runId}}）的单条流式事件载荷
 */
public record ChatRunEvent(String type, String payload) {

    public static final String TYPE_STATUS = "STATUS";
    public static final String TYPE_THINKING = "THINKING";
    public static final String TYPE_CONTENT = "CONTENT";
    public static final String TYPE_DONE = "DONE";
    public static final String TYPE_ERROR = "ERROR";
    public static final String TYPE_STOPPED = "STOPPED";

    public static ChatRunEvent status(String statusJson) {
        return new ChatRunEvent(TYPE_STATUS, statusJson == null ? "" : statusJson);
    }

    public static ChatRunEvent thinking(String delta) {
        return new ChatRunEvent(TYPE_THINKING, delta == null ? "" : delta);
    }

    public static ChatRunEvent content(String delta) {
        return new ChatRunEvent(TYPE_CONTENT, delta == null ? "" : delta);
    }

    public static ChatRunEvent done() {
        return new ChatRunEvent(TYPE_DONE, "[DONE]");
    }

    public static ChatRunEvent error(String message) {
        return new ChatRunEvent(TYPE_ERROR, message == null ? "AI 服务响应异常，请稍后重试" : message);
    }

    public static ChatRunEvent stopped(String stoppedJson) {
        return new ChatRunEvent(TYPE_STOPPED, stoppedJson == null ? "{}" : stoppedJson);
    }

}
