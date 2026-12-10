package com.cat.simple.ai.remote;

import com.cat.common.exception.BaseBusinessException;
import com.cat.simple.ai.config.AiProperties;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;

import java.io.File;
import java.util.Map;

/**
 * MinerU 文档解析远端客户端（基于 Spring {@link RestClient} 实现，无 OpenFeign 强依赖）。
 * <p>
 * 调用 {@code POST {cat.ai.mineru.url}/file_parse} 将 PDF/Office 文档转换为 Markdown 文本。
 */
@Slf4j
@Component
public class MinerUClient {

    private final AiProperties aiProperties;
    private final RestClient restClient;

    @Autowired
    public MinerUClient(AiProperties aiProperties) {
        this.aiProperties = aiProperties;
        AiProperties.MinerUProperties cfg = aiProperties.getMineru();
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout((int) Math.max(1_000L, cfg.getConnectTimeoutMs()));
        factory.setReadTimeout((int) Math.max(5_000L, cfg.getReadTimeoutMs()));
        this.restClient = RestClient.builder()
                .requestFactory(factory)
                .build();
    }

    /**
     * 仅供单元测试注入自定义 {@link RestClient}
     */
    MinerUClient(AiProperties aiProperties, RestClient restClient) {
        this.aiProperties = aiProperties;
        this.restClient = restClient;
    }

    /**
     * 上传本地文件至 MinerU 并提取 Markdown 内容
     *
     * @param file 本地临时文件
     * @return 解析得到的 Markdown 正文
     */
    public String parseToMarkdown(File file) {
        if (file == null || !file.exists() || !file.isFile()) {
            throw new BaseBusinessException("待解析文档文件不存在");
        }
        AiProperties.MinerUProperties cfg = aiProperties.getMineru();
        String baseUrl = normalizeBaseUrl(cfg.getUrl());
        String backend = StringUtils.hasText(cfg.getBackend()) ? cfg.getBackend().trim() : "pipeline";

        MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
        body.add("backend", backend);
        body.add("files", new FileSystemResource(file));

        try {
            JsonNode response = restClient.post()
                    .uri(baseUrl + "/file_parse")
                    .contentType(MediaType.MULTIPART_FORM_DATA)
                    .body(body)
                    .retrieve()
                    .body(JsonNode.class);
            return extractMarkdown(response, stripExtension(file.getName()));
        } catch (BaseBusinessException ex) {
            throw ex;
        } catch (Exception ex) {
            log.error("[MinerU] 文档解析调用失败 file={}", file.getName(), ex);
            throw new BaseBusinessException("文档解析服务调用失败: " + ex.getMessage());
        }
    }

    public static String extractMarkdown(JsonNode response, String fileBaseName) {
        if (response == null || !response.has("results") || !response.get("results").isObject()) {
            throw new BaseBusinessException("文档解析服务返回为空或缺少 results 字段");
        }
        JsonNode results = response.get("results");
        JsonNode target = results.get(fileBaseName);
        if (target == null) {
            for (Map.Entry<String, JsonNode> entry : results.properties()) {
                target = entry.getValue();
                break;
            }
        }
        if (target == null || !target.has("md_content") || target.get("md_content").isNull()) {
            throw new BaseBusinessException("文档解析结果中未找到 Markdown 正文");
        }
        return target.get("md_content").asText("");
    }

    public static String stripExtension(String filename) {
        if (!StringUtils.hasText(filename)) {
            return "";
        }
        int dotIndex = filename.lastIndexOf('.');
        return dotIndex > 0 ? filename.substring(0, dotIndex) : filename;
    }

    private String normalizeBaseUrl(String rawUrl) {
        if (!StringUtils.hasText(rawUrl)) {
            throw new BaseBusinessException("未配置 MinerU 服务地址（cat.ai.mineru.url）");
        }
        String trimmed = rawUrl.trim();
        while (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed;
    }

}
