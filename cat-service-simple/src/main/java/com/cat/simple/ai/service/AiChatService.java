package com.cat.simple.ai.service;

import com.cat.common.model.page.CursorQuery;
import com.cat.common.model.page.CursorResult;
import com.cat.common.model.page.PageQuery;
import com.cat.common.model.page.PageResult;
import com.cat.simple.ai.model.dto.ChatMessageCursorQueryDTO;
import com.cat.simple.ai.model.dto.ChatMessageQueryDTO;
import com.cat.simple.ai.model.dto.ChatRequestDTO;
import com.cat.simple.ai.model.dto.ChatResumeDTO;
import com.cat.simple.ai.model.dto.ChatRetryDTO;
import com.cat.simple.ai.model.dto.ChatStopDTO;
import com.cat.simple.ai.model.vo.AiModelVO;
import com.cat.simple.ai.model.vo.ChatActiveRunVO;
import com.cat.simple.ai.model.vo.ChatMessageVO;
import com.cat.simple.ai.model.vo.ChatSessionVO;
import com.cat.simple.ai.model.vo.ChatStopVO;
import com.cat.simple.file.model.vo.FileInfoVO;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;

/**
 * AI 对话、会话管理与多模态附件业务接口
 */
public interface AiChatService {

    /**
     * 发起对话（{@code stream=true} 返回 {@code SseEmitter} 流式推送，{@code stream=false} 返回 {@code HttpResult<ChatMessageVO>}）
     */
    Object chat(ChatRequestDTO dto);

    /**
     * 断线/刷新续接流式对话（从 Redis Stream 顺序回放并实时跟进，已终结任务单帧闭环）
     */
    SseEmitter resumeChat(ChatResumeDTO dto);

    /**
     * 主动停止指定会话当前正在进行的流式生成（跨节点取消上游、删除本轮预插记录并回滚记忆）
     */
    ChatStopVO stopChat(ChatStopDTO dto);

    /**
     * 对当前会话末尾失败的助手消息执行原地重试（复用原提问与附件，可切换模型）
     */
    Object retryChat(ChatRetryDTO dto);

    /**
     * 查询当前登录用户正在后台生成中的活跃任务摘要列表
     */
    List<ChatActiveRunVO> activeRuns();

    /**
     * 分页查询当前登录用户的对话会话列表（按最后更新时间倒序，支持按标题关键字搜索）
     */
    PageResult<ChatSessionVO> sessions(PageQuery query);

    /**
     * 游标分页查询当前登录用户的对话会话列表（按最后更新时间倒序，支持按标题关键字搜索）
     */
    CursorResult<ChatSessionVO> sessionsCursorPage(CursorQuery query);

    /**
     * 分页查询指定会话的历史消息（校验会话归属权，页间倒序取最新第 N 页、页内反转为时间正序返回）
     */
    PageResult<ChatMessageVO> messages(ChatMessageQueryDTO query);

    /**
     * 游标分页查询指定会话的历史消息（校验会话归属权，按最新倒序截断后反转为时间正序返回）
     */
    CursorResult<ChatMessageVO> messagesCursorPage(ChatMessageCursorQueryDTO query);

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
