package com.cat.simple.ai.run;

import com.cat.simple.ai.model.vo.ChatActiveRunVO;
import com.cat.simple.ai.model.vo.ChatStoppedVO;

import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.function.BiConsumer;

/**
 * AI 流式对话集群运行态存储与跨节点协同抽象。
 * <p>
 * 负责同会话互斥占位、跨会话并发上限、Redis Stream 增量事件读写、节点存活租约、
 * 跨节点记忆回滚快照、原子终态认领及跨节点停止广播。
 */
public interface ChatRunStore {

    /**
     * 记忆快照空哨兵：用于区分“发起本轮前记忆确实为空”与“快照已过期/不存在”
     */
    String EMPTY_MEMORY_SENTINEL = "__EMPTY__";

    /**
     * 原子占位单会话活跃任务（同时校验单用户并发上限并写入初始租约与用户活跃索引）
     *
     * @return {@code true} 表示占位成功；{@code false} 表示该会话已存在其他活跃任务
     */
    boolean tryAcquireSessionRun(String sessionId,
                                 String userId,
                                 ChatActiveRunVO summary,
                                 String nodeId,
                                 int maxRunsPerUser,
                                 Duration leaseTtl);

    /**
     * 更新用户活跃任务索引中的阶段文案（仅当该会话当前仍指向同一 runId 时更新）
     */
    void updateUserRunSummary(String userId, String sessionId, ChatActiveRunVO summary);

    /**
     * 释放单会话活跃占位、移除用户活跃索引并删除租约（仅当占位值为指定 runId 时删除，避免误删新任务）
     */
    void releaseSessionRun(String sessionId, String userId, String runId);

    /**
     * 查询指定会话当前活跃的 runId（无则返回 null）
     */
    String getActiveRunId(String sessionId);

    /**
     * 查询指定用户全部租约仍存活的活跃任务摘要列表（同时清理失效条目）
     */
    List<ChatActiveRunVO> listActiveRuns(String userId);

    /**
     * 查询指定用户全部租约仍存活的活跃会话 ID 集合（用于批量水合 {@code ChatSessionVO.generating}）
     */
    Set<String> listActiveSessionIds(String userId);

    /**
     * 续期执行节点租约
     */
    void renewLease(String runId, String nodeId, Duration leaseTtl);

    /**
     * 检查执行节点租约是否仍存活
     */
    boolean isLeaseAlive(String runId);

    /**
     * 保存本轮开始前的记忆快照（无历史记忆时传 {@link #EMPTY_MEMORY_SENTINEL}）
     */
    void saveMemorySnapshot(String runId, String snapshotJson);

    /**
     * 读取记忆快照（不存在返回 null；本轮前为空返回 {@link #EMPTY_MEMORY_SENTINEL}）
     */
    String getMemorySnapshot(String runId);

    /**
     * 删除记忆快照
     */
    void deleteMemorySnapshot(String runId);

    /**
     * 向任务事件流追加一条事件并返回单调递增的 Entry ID
     */
    String appendEvent(String runId, ChatRunEvent event);

    /**
     * 从指定 {@code lastEventId} 之后阻塞读取事件（{@code lastEventId} 为空表示从 {@code 0-0} 从头读取）
     */
    List<ChatRunStreamEntry> readEvents(String runId, String lastEventId, int count, Duration blockTimeout);

    /**
     * 检查任务事件流是否仍存在（未过期）
     */
    boolean hasStream(String runId);

    /**
     * 终态后缩短事件流 TTL（如 60 秒）以便竞态续接后自动释放
     */
    void shortenStreamTtl(String runId, Duration ttl);

    /**
     * 写入显式取消标记
     */
    void markCancelled(String runId);

    /**
     * 判断任务是否已被显式取消
     */
    boolean isCancelled(String runId);

    /**
     * 原子认领任务终态处理权（确保 COMPLETED / FAILED / STOPPED 仅由唯一胜出路径执行落盘与清理）
     */
    boolean tryClaimFinalize(String runId, String outcome);

    /**
     * 跨节点广播主动停止指令
     */
    void publishCancel(String sessionId, String runId);

    /**
     * 订阅跨节点主动停止广播（入参为 sessionId, runId）
     */
    void subscribeCancel(BiConsumer<String, String> listener);

    /**
     * 写入主动停止短留标记（供其他标签页或竞态重连精准收到 {@code event: stopped}）
     */
    void saveStoppedMarker(String runId, ChatStoppedVO stoppedVO);

    /**
     * 读取主动停止短留标记
     */
    ChatStoppedVO getStoppedMarker(String runId);

}
