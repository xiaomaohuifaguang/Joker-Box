package com.cat.common.rpc.feign;

import com.cat.common.exception.BaseBusinessException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import feign.Response;
import feign.codec.ErrorDecoder;
import lombok.extern.slf4j.Slf4j;
import org.springframework.util.StringUtils;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * OpenFeign 统一错误解码器：
 * 当下游服务返回非 2xx 且响应体为标准 {@code HttpResult} JSON（包含数值型 {@code code} 与非空 {@code msg}）时，
 * 自动还原为 {@link BaseBusinessException}，避免上游将业务异常笼统包装为 500 {@code FeignException}。
 * 非标准 JSON 或读取失败时安全降级回 {@link ErrorDecoder.Default}。
 */
@Slf4j
public class RpcFeignErrorDecoder implements ErrorDecoder {

    private static final int MAX_BODY_BYTES = 64 * 1024;

    private final ObjectMapper objectMapper;
    private final ErrorDecoder delegate = new ErrorDecoder.Default();

    public RpcFeignErrorDecoder(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public Exception decode(String methodKey, Response response) {
        if (response != null && response.body() != null) {
            try {
                byte[] bytes = readBounded(response.body().asInputStream());
                if (bytes.length > 0) {
                    BaseBusinessException businessException = tryParseHttpResult(bytes);
                    if (businessException != null) {
                        return businessException;
                    }
                    // 重新挂载已读取的字节流供默认 ErrorDecoder 保留原始报文信息
                    Response buffered = response.toBuilder().body(bytes).build();
                    return delegate.decode(methodKey, buffered);
                }
            } catch (Exception ex) {
                log.debug("[RPC] 解析下游错误响应失败，降级默认 ErrorDecoder (method={}): {}", methodKey, ex.getMessage());
            }
        }
        return delegate.decode(methodKey, response);
    }

    private BaseBusinessException tryParseHttpResult(byte[] bytes) {
        try {
            JsonNode root = objectMapper.readTree(new String(bytes, StandardCharsets.UTF_8));
            if (root != null && root.isObject()) {
                JsonNode codeNode = root.get("code");
                JsonNode msgNode = root.get("msg");
                if (codeNode != null && codeNode.isIntegralNumber()
                        && msgNode != null && msgNode.isTextual()
                        && StringUtils.hasText(msgNode.asText())) {
                    return new BaseBusinessException(codeNode.asLong(), msgNode.asText());
                }
            }
        } catch (IOException ignored) {
            // 非 JSON 响应交由默认 ErrorDecoder 处理
        }
        return null;
    }

    private byte[] readBounded(InputStream inputStream) throws IOException {
        if (inputStream == null) {
            return new byte[0];
        }
        try (InputStream in = inputStream; ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int remaining = MAX_BODY_BYTES;
            int read;
            while (remaining > 0 && (read = in.read(buffer, 0, Math.min(buffer.length, remaining))) != -1) {
                out.write(buffer, 0, read);
                remaining -= read;
            }
            return out.toByteArray();
        }
    }

}
