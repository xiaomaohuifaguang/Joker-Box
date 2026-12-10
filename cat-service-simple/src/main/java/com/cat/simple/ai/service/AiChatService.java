package com.cat.simple.ai.service;

import com.cat.simple.ai.model.dto.ChatRequestDTO;
import com.cat.simple.ai.model.vo.AiModelVO;
import com.cat.simple.ai.model.vo.ChatMessageVO;
import com.cat.simple.ai.model.vo.ChatSessionVO;
import com.cat.simple.file.model.vo.FileInfoVO;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

/**
 * AI 对话、会话管理与多模态附件业务接口
 */
public interface AiChatService {

    /**
     * 发起对话（{@code stream=true} 返回 {@code SseEmitter} 流式推送，{@code stream=false} 返回 {@code Result<ChatMessageVO>}）
     */
    Object chat(ChatRequestDTO dto);

    /**
     * 查询当前登录用户的对话会话列表（按最后更新时间倒序）
     */
    List<ChatSessionVO> sessions();

    /**
     * 查询指定会话的历史消息列表（校验会话归属权，按时间顺序升序返回）
     */
    List<ChatMessageVO> messages(String sessionId);

    /**
     * 查询可用的对话模型列表（脱敏视图）
     */
    List<AiModelVO> chatModels();

    /**
     * 上传对话附件（仅允许常见图片及 PDF/Office 文档）
     */
    FileInfoVO fileUpload(MultipartFile file);

    /**
     * 下载对话附件
     */
    void fileDownload(String fileId, HttpServletRequest request, HttpServletResponse response);

}
