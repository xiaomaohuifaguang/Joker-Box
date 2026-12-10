package com.cat.simple.ai.tools.file;

import com.cat.simple.ai.remote.MinerUClient;
import com.cat.simple.file.service.FileService;
import dev.langchain4j.agent.tool.P;
import dev.langchain4j.agent.tool.Tool;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;

/**
 * AI 文档解析工具（基于 MinerU 将用户上传的 Agent 文档转换为 Markdown 供大模型阅读）
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class FileParseTools {

    private final MinerUClient minerUClient;
    private final FileService fileService;

    /**
     * 通过 Agent 文件 ID 将文档解析为 Markdown 文本，解析结束后无论成功与否均清理临时文件
     */
    @Tool("通过文件id将文件转markdown格式 注意仅支持文档类型")
    public String parseToMarkdown(@P("文件id") String fileId) {
        String savePath = fileService.saveLocalAgentFileById(fileId);
        File tempFile = new File(savePath);
        try {
            return minerUClient.parseToMarkdown(tempFile);
        } finally {
            try {
                Files.deleteIfExists(tempFile.toPath());
            } catch (IOException ex) {
                log.warn("[FileParseTools] 清理临时解析文件失败 path={}", savePath, ex);
            }
        }
    }

}
