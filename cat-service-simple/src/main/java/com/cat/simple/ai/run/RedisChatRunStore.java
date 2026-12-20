package com.cat.simple.ai.run;

import com.cat.common.cache.CacheKey;
import com.cat.common.exception.BaseBusinessException;
import com.cat.simple.ai.constant.AiConstants;
import com.cat.simple.ai.model.vo.ChatActiveRunVO;
import com.cat.simple.ai.model.vo.ChatStoppedVO;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RBucket;
import org.redisson.api.RMap;
import org.redisson.api.RStream;
import org.redisson.api.RTopic;
import org.redisson.api.RedissonClient;
import org.redisson.api.stream.StreamAddArgs;
import org.redisson.api.stream.StreamMessageId;
import org.redisson.api.stream.StreamReadArgs;
import org.redisson.client.codec.StringCodec;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;

/**
 * 基于 Redisson（{@link RStream} / {@link RTopic} / {@link RBucket} / {@link RMap}）的集群版 {@link ChatRunStore}。
 * <p>
 * <ul>
 *   <li>全部 Key 自动拼接 {@code ${spring.application.name}:} 服务前缀并显式设置有限 TTL（严禁永不过期 Key）；</li>
 *   <li>当运行环境未装配 {@link RedissonClient}（如离线测试或极简降级模式）时自动回退至 {@link InMemoryChatRunStore}。</li>
 * </ul>
 */
@Slf4j
@Component
public class RedisChatRunStore implements ChatRunStore, DisposableBean {

    private static final String FIELD_TYPE = "t";
    private static final String FIELD_PAYLOAD = "p";
    private static final StreamMessageId STREAM_START_ID = new StreamMessageId(0, 0);

    private final ObjectProvider<RedissonClient> redissonProvider;
    private final ObjectMapper objectMapper;
    private final String keyPrefix;
    private final InMemoryChatRunStore fallback = new InMemoryChatRunStore();
    private final CopyOnWriteArrayList<Integer> topicListenerIds = new CopyOnWriteArrayList<>();

    @Autowired
    public RedisChatRunStore(ObjectProvider<RedissonClient> redissonProvider,
                             ObjectMapper objectMapper,
                             @Value("${spring.application.name:joker-box}") String applicationName) {
        this.redissonProvider = redissonProvider;
        this.objectMapper = objectMapper;
        this.keyPrefix = normalizePrefix(applicationName);
    }

    @Override
    public boolean tryAcquireSessionRun(String sessionId,
                                        String userId,
                                        ChatActiveRunVO summary,
                                        String nodeId,
                                        int maxRunsPerUser,
                                        Duration leaseTtl) {
        RedissonClient redisson = redissonProvider.getIfAvailable();
        if (redisson == null) {
            return fallback.tryAcquireSessionRun(sessionId, userId, summary, nodeId, maxRunsPerUser, leaseTtl);
        }
        if (!StringUtils.hasText(sessionId) || summary == null || !StringUtils.hasText(summary.getRunId())) {
            return false;
        }
        String runId = summary.getRunId();
        int limit = Math.max(1, maxRunsPerUser);

        RMap<String, String> userMap = userRunsMap(redisson, userId);
        List<ChatActiveRunVO> aliveRuns = pruneAndReadUserRuns(redisson, userMap);
        long otherActive = aliveRuns.stream()
                .filter(vo -> !sessionId.equals(vo.getSessionId()))
                .count();
        if (otherActive >= limit) {
            throw new BaseBusinessException("同时生成中的会话数已达上限（" + limit + " 个），请等待任一会话完成或先停止");
        }

        RBucket<String> activeBucket = stringBucket(redisson, AiConstants.CHAT_SESSION_ACTIVE, sessionId);
        boolean acquired = activeBucket.setIfAbsent(runId, AiConstants.CHAT_SESSION_ACTIVE.ttl());
        if (!acquired) {
            return false;
        }
        renewLease(runId, nodeId, leaseTtl);
        userMap.put(sessionId, writeJsonQuietly(summary));
        userMap.expire(AiConstants.CHAT_USER_RUNS.ttl());
        return true;
    }

    @Override
    public void updateUserRunSummary(String userId, String sessionId, ChatActiveRunVO summary) {
        RedissonClient redisson = redissonProvider.getIfAvailable();
        if (redisson == null) {
            fallback.updateUserRunSummary(userId, sessionId, summary);
            return;
        }
        if (!StringUtils.hasText(userId) || !StringUtils.hasText(sessionId) || summary == null) {
            return;
        }
        String activeRunId = getActiveRunId(sessionId);
        if (!Objects.equals(activeRunId, summary.getRunId())) {
            return;
        }
        RMap<String, String> userMap = userRunsMap(redisson, userId);
        userMap.put(sessionId, writeJsonQuietly(summary));
        userMap.expire(AiConstants.CHAT_USER_RUNS.ttl());
    }

    @Override
    public void releaseSessionRun(String sessionId, String userId, String runId) {
        RedissonClient redisson = redissonProvider.getIfAvailable();
        if (redisson == null) {
            fallback.releaseSessionRun(sessionId, userId, runId);
            return;
        }
        if (StringUtils.hasText(sessionId) && StringUtils.hasText(runId)) {
            RBucket<String> activeBucket = stringBucket(redisson, AiConstants.CHAT_SESSION_ACTIVE, sessionId);
            if (runId.equals(activeBucket.get())) {
                activeBucket.delete();
            }
        }
        if (StringUtils.hasText(userId) && StringUtils.hasText(sessionId) && StringUtils.hasText(runId)) {
            RMap<String, String> userMap = userRunsMap(redisson, userId);
            String raw = userMap.get(sessionId);
            ChatActiveRunVO current = readJsonQuietly(raw, ChatActiveRunVO.class);
            if (current == null || runId.equals(current.getRunId())) {
                userMap.remove(sessionId);
            }
        }
        if (StringUtils.hasText(runId)) {
            stringBucket(redisson, AiConstants.CHAT_RUN_LEASE, runId).delete();
        }
    }

    @Override
    public String getActiveRunId(String sessionId) {
        RedissonClient redisson = redissonProvider.getIfAvailable();
        if (redisson == null) {
            return fallback.getActiveRunId(sessionId);
        }
        if (!StringUtils.hasText(sessionId)) {
            return null;
        }
        return stringBucket(redisson, AiConstants.CHAT_SESSION_ACTIVE, sessionId).get();
    }

    @Override
    public List<ChatActiveRunVO> listActiveRuns(String userId) {
        RedissonClient redisson = redissonProvider.getIfAvailable();
        if (redisson == null) {
            return fallback.listActiveRuns(userId);
        }
        if (!StringUtils.hasText(userId)) {
            return Collections.emptyList();
        }
        return pruneAndReadUserRuns(redisson, userRunsMap(redisson, userId));
    }

    @Override
    public Set<String> listActiveSessionIds(String userId) {
        List<ChatActiveRunVO> runs = listActiveRuns(userId);
        if (runs.isEmpty()) {
            return Collections.emptySet();
        }
        Set<String> ids = new HashSet<>(runs.size());
        for (ChatActiveRunVO run : runs) {
            ids.add(run.getSessionId());
        }
        return ids;
    }

    @Override
    public void renewLease(String runId, String nodeId, Duration leaseTtl) {
        RedissonClient redisson = redissonProvider.getIfAvailable();
        if (redisson == null) {
            fallback.renewLease(runId, nodeId, leaseTtl);
            return;
        }
        if (!StringUtils.hasText(runId)) {
            return;
        }
        Duration ttl = (leaseTtl == null || leaseTtl.isNegative() || leaseTtl.isZero())
                ? AiConstants.CHAT_RUN_LEASE.ttl()
                : leaseTtl;
        stringBucket(redisson, AiConstants.CHAT_RUN_LEASE, runId).set(
                StringUtils.hasText(nodeId) ? nodeId : "node", ttl);
    }

    @Override
    public boolean isLeaseAlive(String runId) {
        RedissonClient redisson = redissonProvider.getIfAvailable();
        if (redisson == null) {
            return fallback.isLeaseAlive(runId);
        }
        if (!StringUtils.hasText(runId)) {
            return false;
        }
        return stringBucket(redisson, AiConstants.CHAT_RUN_LEASE, runId).isExists();
    }

    @Override
    public void saveMemorySnapshot(String runId, String snapshotJson) {
        RedissonClient redisson = redissonProvider.getIfAvailable();
        if (redisson == null) {
            fallback.saveMemorySnapshot(runId, snapshotJson);
            return;
        }
        if (!StringUtils.hasText(runId) || snapshotJson == null) {
            return;
        }
        stringBucket(redisson, AiConstants.CHAT_RUN_MEM_SNAPSHOT, runId)
                .set(snapshotJson, AiConstants.CHAT_RUN_MEM_SNAPSHOT.ttl());
    }

    @Override
    public String getMemorySnapshot(String runId) {
        RedissonClient redisson = redissonProvider.getIfAvailable();
        if (redisson == null) {
            return fallback.getMemorySnapshot(runId);
        }
        if (!StringUtils.hasText(runId)) {
            return null;
        }
        return stringBucket(redisson, AiConstants.CHAT_RUN_MEM_SNAPSHOT, runId).get();
    }

    @Override
    public void deleteMemorySnapshot(String runId) {
        RedissonClient redisson = redissonProvider.getIfAvailable();
        if (redisson == null) {
            fallback.deleteMemorySnapshot(runId);
            return;
        }
        if (StringUtils.hasText(runId)) {
            stringBucket(redisson, AiConstants.CHAT_RUN_MEM_SNAPSHOT, runId).delete();
        }
    }

    @Override
    public String appendEvent(String runId, ChatRunEvent event) {
        RedissonClient redisson = redissonProvider.getIfAvailable();
        if (redisson == null) {
            return fallback.appendEvent(runId, event);
        }
        RStream<String, String> stream = runStream(redisson, runId);
        StreamMessageId id = stream.add(StreamAddArgs.entries(
                FIELD_TYPE, event.type(),
                FIELD_PAYLOAD, event.payload() == null ? "" : event.payload()));
        stream.expire(AiConstants.CHAT_RUN_STREAM.ttl());
        return id == null ? null : id.toString();
    }

    @Override
    public List<ChatRunStreamEntry> readEvents(String runId, String lastEventId, int count, Duration blockTimeout) {
        RedissonClient redisson = redissonProvider.getIfAvailable();
        if (redisson == null) {
            return fallback.readEvents(runId, lastEventId, count, blockTimeout);
        }
        RStream<String, String> stream = runStream(redisson, runId);
        StreamMessageId cursor = parseStreamMessageId(lastEventId);
        StreamReadArgs args = StreamReadArgs.greaterThan(cursor).count(Math.max(1, count));
        if (blockTimeout != null && !blockTimeout.isNegative() && !blockTimeout.isZero()) {
            args.timeout(blockTimeout);
        }
        Map<StreamMessageId, Map<String, String>> raw = stream.read(args);
        if (raw == null || raw.isEmpty()) {
            return Collections.emptyList();
        }
        List<ChatRunStreamEntry> entries = new ArrayList<>(raw.size());
        for (Map.Entry<StreamMessageId, Map<String, String>> item : raw.entrySet()) {
            Map<String, String> fields = item.getValue();
            if (fields == null) {
                continue;
            }
            String type = fields.get(FIELD_TYPE);
            String payload = fields.getOrDefault(FIELD_PAYLOAD, "");
            if (StringUtils.hasText(type)) {
                entries.add(new ChatRunStreamEntry(item.getKey().toString(), new ChatRunEvent(type, payload)));
            }
        }
        return entries;
    }

    @Override
    public boolean hasStream(String runId) {
        RedissonClient redisson = redissonProvider.getIfAvailable();
        if (redisson == null) {
            return fallback.hasStream(runId);
        }
        if (!StringUtils.hasText(runId)) {
            return false;
        }
        return runStream(redisson, runId).isExists();
    }

    @Override
    public void shortenStreamTtl(String runId, Duration ttl) {
        RedissonClient redisson = redissonProvider.getIfAvailable();
        if (redisson == null) {
            fallback.shortenStreamTtl(runId, ttl);
            return;
        }
        if (!StringUtils.hasText(runId)) {
            return;
        }
        Duration effective = (ttl == null || ttl.isNegative() || ttl.isZero()) ? Duration.ofSeconds(60) : ttl;
        RStream<String, String> stream = runStream(redisson, runId);
        if (stream.isExists()) {
            stream.expire(effective);
        }
    }

    @Override
    public void markCancelled(String runId) {
        RedissonClient redisson = redissonProvider.getIfAvailable();
        if (redisson == null) {
            fallback.markCancelled(runId);
            return;
        }
        if (StringUtils.hasText(runId)) {
            stringBucket(redisson, AiConstants.CHAT_RUN_CANCELLED, runId)
                    .set("1", AiConstants.CHAT_RUN_CANCELLED.ttl());
        }
    }

    @Override
    public boolean isCancelled(String runId) {
        RedissonClient redisson = redissonProvider.getIfAvailable();
        if (redisson == null) {
            return fallback.isCancelled(runId);
        }
        return StringUtils.hasText(runId)
                && stringBucket(redisson, AiConstants.CHAT_RUN_CANCELLED, runId).isExists();
    }

    @Override
    public boolean tryClaimFinalize(String runId, String outcome) {
        RedissonClient redisson = redissonProvider.getIfAvailable();
        if (redisson == null) {
            return fallback.tryClaimFinalize(runId, outcome);
        }
        if (!StringUtils.hasText(runId)) {
            return false;
        }
        return stringBucket(redisson, AiConstants.CHAT_RUN_FINALIZED, runId)
                .setIfAbsent(StringUtils.hasText(outcome) ? outcome : "FINALIZED", AiConstants.CHAT_RUN_FINALIZED.ttl());
    }

    @Override
    public void publishCancel(String sessionId, String runId) {
        RedissonClient redisson = redissonProvider.getIfAvailable();
        if (redisson == null) {
            fallback.publishCancel(sessionId, runId);
            return;
        }
        Map<String, String> msg = new LinkedHashMap<>();
        msg.put("sessionId", sessionId == null ? "" : sessionId);
        msg.put("runId", runId == null ? "" : runId);
        cancelTopic(redisson).publish(writeJsonQuietly(msg));
    }

    @Override
    public void subscribeCancel(BiConsumer<String, String> listener) {
        if (listener == null) {
            return;
        }
        RedissonClient redisson = redissonProvider.getIfAvailable();
        if (redisson == null) {
            fallback.subscribeCancel(listener);
            return;
        }
        int id = cancelTopic(redisson).addListener(String.class, (channel, rawMsg) -> {
            if (!StringUtils.hasText(rawMsg)) {
                return;
            }
            try {
                JsonNode node = objectMapper.readTree(rawMsg);
                String sessionId = node.path("sessionId").asText("");
                String runId = node.path("runId").asText("");
                if (StringUtils.hasText(runId)) {
                    listener.accept(sessionId, runId);
                }
            } catch (Exception ex) {
                log.warn("[AI-Run] 解析跨节点取消广播消息失败: {}", ex.getMessage());
            }
        });
        topicListenerIds.add(id);
    }

    @Override
    public void saveStoppedMarker(String runId, ChatStoppedVO stoppedVO) {
        RedissonClient redisson = redissonProvider.getIfAvailable();
        if (redisson == null) {
            fallback.saveStoppedMarker(runId, stoppedVO);
            return;
        }
        if (StringUtils.hasText(runId) && stoppedVO != null) {
            stringBucket(redisson, AiConstants.CHAT_RUN_STOPPED, runId)
                    .set(writeJsonQuietly(stoppedVO), AiConstants.CHAT_RUN_STOPPED.ttl());
        }
    }

    @Override
    public ChatStoppedVO getStoppedMarker(String runId) {
        RedissonClient redisson = redissonProvider.getIfAvailable();
        if (redisson == null) {
            return fallback.getStoppedMarker(runId);
        }
        if (!StringUtils.hasText(runId)) {
            return null;
        }
        String raw = stringBucket(redisson, AiConstants.CHAT_RUN_STOPPED, runId).get();
        return readJsonQuietly(raw, ChatStoppedVO.class);
    }

    @Override
    public void destroy() {
        RedissonClient redisson = redissonProvider.getIfAvailable();
        if (redisson != null && !topicListenerIds.isEmpty()) {
            try {
                RTopic topic = cancelTopic(redisson);
                for (Integer listenerId : topicListenerIds) {
                    topic.removeListener(listenerId);
                }
            } catch (Exception ex) {
                log.debug("[AI-Run] 注销取消广播监听器异常: {}", ex.getMessage());
            } finally {
                topicListenerIds.clear();
            }
        }
    }

    static StreamMessageId parseStreamMessageId(String rawId) {
        if (!StringUtils.hasText(rawId)) {
            return STREAM_START_ID;
        }
        String trimmed = rawId.trim();
        int dash = trimmed.indexOf('-');
        try {
            if (dash < 0) {
                return new StreamMessageId(Long.parseLong(trimmed), 0L);
            }
            long id0 = Long.parseLong(trimmed.substring(0, dash));
            long id1 = Long.parseLong(trimmed.substring(dash + 1));
            return new StreamMessageId(id0, id1);
        } catch (NumberFormatException ex) {
            return STREAM_START_ID;
        }
    }

    String buildKey(CacheKey cacheKey, Object... args) {
        return keyPrefix + cacheKey.key(args);
    }

    private List<ChatActiveRunVO> pruneAndReadUserRuns(RedissonClient redisson, RMap<String, String> userMap) {
        Map<String, String> all = userMap.readAllMap();
        if (all == null || all.isEmpty()) {
            return Collections.emptyList();
        }
        List<ChatActiveRunVO> alive = new ArrayList<>();
        for (Map.Entry<String, String> entry : all.entrySet()) {
            String sid = entry.getKey();
            ChatActiveRunVO vo = readJsonQuietly(entry.getValue(), ChatActiveRunVO.class);
            if (vo == null || !StringUtils.hasText(vo.getRunId())) {
                userMap.remove(sid);
                continue;
            }
            String activeRunId = stringBucket(redisson, AiConstants.CHAT_SESSION_ACTIVE, sid).get();
            if (!Objects.equals(activeRunId, vo.getRunId())
                    || !stringBucket(redisson, AiConstants.CHAT_RUN_LEASE, vo.getRunId()).isExists()) {
                userMap.remove(sid);
                continue;
            }
            alive.add(vo);
        }
        return alive;
    }

    private RBucket<String> stringBucket(RedissonClient redisson, CacheKey cacheKey, Object... args) {
        return redisson.getBucket(buildKey(cacheKey, args), StringCodec.INSTANCE);
    }

    private RMap<String, String> userRunsMap(RedissonClient redisson, String userId) {
        return redisson.getMap(buildKey(AiConstants.CHAT_USER_RUNS, userId), StringCodec.INSTANCE);
    }

    private RStream<String, String> runStream(RedissonClient redisson, String runId) {
        return redisson.getStream(buildKey(AiConstants.CHAT_RUN_STREAM, runId), StringCodec.INSTANCE);
    }

    private RTopic cancelTopic(RedissonClient redisson) {
        return redisson.getTopic(keyPrefix + AiConstants.CHAT_RUN_CANCEL_TOPIC, StringCodec.INSTANCE);
    }

    private String writeJsonQuietly(Object obj) {
        try {
            return objectMapper.writeValueAsString(obj);
        } catch (Exception ex) {
            throw new IllegalStateException("序列化 AI 运行态对象失败", ex);
        }
    }

    private <T> T readJsonQuietly(String raw, Class<T> type) {
        if (!StringUtils.hasText(raw)) {
            return null;
        }
        try {
            return objectMapper.readValue(raw, type);
        } catch (Exception ex) {
            log.warn("[AI-Run] 反序列化运行态 JSON 失败 type={}: {}", type.getSimpleName(), ex.getMessage());
            return null;
        }
    }

    private static String normalizePrefix(String appName) {
        if (!StringUtils.hasText(appName)) {
            return "";
        }
        String trimmed = appName.trim();
        return trimmed.endsWith(":") ? trimmed : trimmed + ":";
    }

}
