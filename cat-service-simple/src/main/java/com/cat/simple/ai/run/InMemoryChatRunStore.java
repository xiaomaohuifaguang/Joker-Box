package com.cat.simple.ai.run;

import com.cat.common.exception.BaseBusinessException;
import com.cat.simple.ai.model.vo.ChatActiveRunVO;
import com.cat.simple.ai.model.vo.ChatStoppedVO;
import org.springframework.util.StringUtils;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.BiConsumer;

/**
 * 内存版 {@link ChatRunStore} 实现：用于离线单元测试及未装配 Redisson 的本地降级场景。
 */
public class InMemoryChatRunStore implements ChatRunStore {

    private final ConcurrentHashMap<String, String> sessionActive = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, ConcurrentHashMap<String, ChatActiveRunVO>> userRuns = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, LeaseEntry> leases = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, String> memorySnapshots = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Boolean> cancelledRuns = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, String> finalizedRuns = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, ChatStoppedVO> stoppedMarkers = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, InMemoryStream> streams = new ConcurrentHashMap<>();
    private final CopyOnWriteArrayList<BiConsumer<String, String>> cancelListeners = new CopyOnWriteArrayList<>();

    @Override
    public boolean tryAcquireSessionRun(String sessionId,
                                        String userId,
                                        ChatActiveRunVO summary,
                                        String nodeId,
                                        int maxRunsPerUser,
                                        Duration leaseTtl) {
        if (!StringUtils.hasText(sessionId) || summary == null || !StringUtils.hasText(summary.getRunId())) {
            return false;
        }
        String runId = summary.getRunId();
        int limit = Math.max(1, maxRunsPerUser);
        ConcurrentHashMap<String, ChatActiveRunVO> userMap =
                userRuns.computeIfAbsent(userId, k -> new ConcurrentHashMap<>());
        pruneStaleUserRuns(userMap);
        long otherActive = userMap.keySet().stream().filter(sid -> !sid.equals(sessionId)).count();
        if (otherActive >= limit) {
            throw new BaseBusinessException("同时生成中的会话数已达上限（" + limit + " 个），请等待任一会话完成或先停止");
        }
        String existing = sessionActive.putIfAbsent(sessionId, runId);
        if (existing != null) {
            return false;
        }
        renewLease(runId, nodeId, leaseTtl);
        userMap.put(sessionId, copySummary(summary));
        return true;
    }

    @Override
    public void updateUserRunSummary(String userId, String sessionId, ChatActiveRunVO summary) {
        if (!StringUtils.hasText(userId) || !StringUtils.hasText(sessionId) || summary == null) {
            return;
        }
        ConcurrentHashMap<String, ChatActiveRunVO> userMap = userRuns.get(userId);
        if (userMap == null) {
            return;
        }
        userMap.computeIfPresent(sessionId, (sid, current) ->
                Objects.equals(current.getRunId(), summary.getRunId()) ? copySummary(summary) : current);
    }

    @Override
    public void releaseSessionRun(String sessionId, String userId, String runId) {
        if (StringUtils.hasText(sessionId) && StringUtils.hasText(runId)) {
            sessionActive.remove(sessionId, runId);
        }
        if (StringUtils.hasText(userId) && StringUtils.hasText(sessionId) && StringUtils.hasText(runId)) {
            ConcurrentHashMap<String, ChatActiveRunVO> userMap = userRuns.get(userId);
            if (userMap != null) {
                userMap.computeIfPresent(sessionId, (sid, current) ->
                        Objects.equals(current.getRunId(), runId) ? null : current);
            }
        }
        if (StringUtils.hasText(runId)) {
            leases.remove(runId);
        }
    }

    @Override
    public String getActiveRunId(String sessionId) {
        return StringUtils.hasText(sessionId) ? sessionActive.get(sessionId) : null;
    }

    @Override
    public List<ChatActiveRunVO> listActiveRuns(String userId) {
        if (!StringUtils.hasText(userId)) {
            return Collections.emptyList();
        }
        ConcurrentHashMap<String, ChatActiveRunVO> userMap = userRuns.get(userId);
        if (userMap == null || userMap.isEmpty()) {
            return Collections.emptyList();
        }
        pruneStaleUserRuns(userMap);
        List<ChatActiveRunVO> result = new ArrayList<>(userMap.size());
        for (ChatActiveRunVO item : userMap.values()) {
            result.add(copySummary(item));
        }
        return result;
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
        if (!StringUtils.hasText(runId)) {
            return;
        }
        long ttlMs = leaseTtl == null ? 45_000L : Math.max(1_000L, leaseTtl.toMillis());
        leases.put(runId, new LeaseEntry(nodeId, System.currentTimeMillis() + ttlMs));
    }

    @Override
    public boolean isLeaseAlive(String runId) {
        if (!StringUtils.hasText(runId)) {
            return false;
        }
        LeaseEntry entry = leases.get(runId);
        if (entry == null) {
            return false;
        }
        if (entry.expireAtMillis() < System.currentTimeMillis()) {
            leases.remove(runId, entry);
            return false;
        }
        return true;
    }

    /**
     * 仅供单测模拟执行节点宕机后租约过期
     */
    public void expireLeaseForTest(String runId) {
        leases.remove(runId);
    }

    /**
     * 仅供单测模拟 Stream 已过期
     */
    public void expireStreamForTest(String runId) {
        streams.remove(runId);
    }

    @Override
    public void saveMemorySnapshot(String runId, String snapshotJson) {
        if (StringUtils.hasText(runId) && snapshotJson != null) {
            memorySnapshots.put(runId, snapshotJson);
        }
    }

    @Override
    public String getMemorySnapshot(String runId) {
        return StringUtils.hasText(runId) ? memorySnapshots.get(runId) : null;
    }

    @Override
    public void deleteMemorySnapshot(String runId) {
        if (StringUtils.hasText(runId)) {
            memorySnapshots.remove(runId);
        }
    }

    @Override
    public String appendEvent(String runId, ChatRunEvent event) {
        InMemoryStream stream = streams.computeIfAbsent(runId, k -> new InMemoryStream());
        return stream.append(event);
    }

    @Override
    public List<ChatRunStreamEntry> readEvents(String runId, String lastEventId, int count, Duration blockTimeout) {
        InMemoryStream stream = streams.get(runId);
        if (stream == null) {
            if (blockTimeout != null && !blockTimeout.isZero() && !blockTimeout.isNegative()) {
                stream = streams.computeIfAbsent(runId, k -> new InMemoryStream());
            } else {
                return Collections.emptyList();
            }
        }
        return stream.readAfter(lastEventId, Math.max(1, count), blockTimeout);
    }

    @Override
    public boolean hasStream(String runId) {
        InMemoryStream stream = streams.get(runId);
        return stream != null && !stream.isEmpty();
    }

    @Override
    public void shortenStreamTtl(String runId, Duration ttl) {
        // 内存实现无需额外定时清理，保留供紧随其后的竞态续接读取
    }

    @Override
    public void markCancelled(String runId) {
        if (StringUtils.hasText(runId)) {
            cancelledRuns.put(runId, Boolean.TRUE);
        }
    }

    @Override
    public boolean isCancelled(String runId) {
        return StringUtils.hasText(runId) && Boolean.TRUE.equals(cancelledRuns.get(runId));
    }

    @Override
    public boolean tryClaimFinalize(String runId, String outcome) {
        if (!StringUtils.hasText(runId)) {
            return false;
        }
        return finalizedRuns.putIfAbsent(runId, outcome == null ? "FINALIZED" : outcome) == null;
    }

    @Override
    public void publishCancel(String sessionId, String runId) {
        for (BiConsumer<String, String> listener : cancelListeners) {
            listener.accept(sessionId, runId);
        }
    }

    @Override
    public void subscribeCancel(BiConsumer<String, String> listener) {
        if (listener != null) {
            cancelListeners.add(listener);
        }
    }

    @Override
    public void saveStoppedMarker(String runId, ChatStoppedVO stoppedVO) {
        if (StringUtils.hasText(runId) && stoppedVO != null) {
            stoppedMarkers.put(runId, stoppedVO);
        }
    }

    @Override
    public ChatStoppedVO getStoppedMarker(String runId) {
        return StringUtils.hasText(runId) ? stoppedMarkers.get(runId) : null;
    }

    private void pruneStaleUserRuns(ConcurrentHashMap<String, ChatActiveRunVO> userMap) {
        for (Map.Entry<String, ChatActiveRunVO> entry : userMap.entrySet()) {
            String sid = entry.getKey();
            ChatActiveRunVO vo = entry.getValue();
            if (vo == null || !StringUtils.hasText(vo.getRunId())
                    || !Objects.equals(sessionActive.get(sid), vo.getRunId())
                    || !isLeaseAlive(vo.getRunId())) {
                userMap.remove(sid, vo);
            }
        }
    }

    private ChatActiveRunVO copySummary(ChatActiveRunVO src) {
        return new ChatActiveRunVO()
                .setSessionId(src.getSessionId())
                .setRunId(src.getRunId())
                .setMessageId(src.getMessageId())
                .setTitle(src.getTitle())
                .setStage(src.getStage())
                .setStatusText(src.getStatusText())
                .setStartTime(src.getStartTime());
    }

    private record LeaseEntry(String nodeId, long expireAtMillis) {
    }

    private static final class InMemoryStream {

        private final ReentrantLock lock = new ReentrantLock();
        private final Condition newEntryCondition = lock.newCondition();
        private final AtomicLong seqGen = new AtomicLong(0L);
        private final List<ChatRunStreamEntry> entries = new ArrayList<>();

        String append(ChatRunEvent event) {
            lock.lock();
            try {
                long seq = seqGen.incrementAndGet();
                String entryId = seq + "-0";
                entries.add(new ChatRunStreamEntry(entryId, event));
                newEntryCondition.signalAll();
                return entryId;
            } finally {
                lock.unlock();
            }
        }

        boolean isEmpty() {
            lock.lock();
            try {
                return entries.isEmpty();
            } finally {
                lock.unlock();
            }
        }

        List<ChatRunStreamEntry> readAfter(String lastEventId, int count, Duration blockTimeout) {
            long afterSeq = parseSeq(lastEventId);
            long deadlineNanos = blockTimeout == null || blockTimeout.isNegative() || blockTimeout.isZero()
                    ? 0L
                    : System.nanoTime() + blockTimeout.toNanos();
            lock.lock();
            try {
                while (true) {
                    List<ChatRunStreamEntry> matched = collectAfter(afterSeq, count);
                    if (!matched.isEmpty() || deadlineNanos <= 0L) {
                        return matched;
                    }
                    long remaining = deadlineNanos - System.nanoTime();
                    if (remaining <= 0L) {
                        return Collections.emptyList();
                    }
                    try {
                        newEntryCondition.await(remaining, TimeUnit.NANOSECONDS);
                    } catch (InterruptedException ex) {
                        Thread.currentThread().interrupt();
                        return Collections.emptyList();
                    }
                }
            } finally {
                lock.unlock();
            }
        }

        private List<ChatRunStreamEntry> collectAfter(long afterSeq, int count) {
            List<ChatRunStreamEntry> matched = new ArrayList<>();
            for (ChatRunStreamEntry item : entries) {
                if (parseSeq(item.entryId()) > afterSeq) {
                    matched.add(item);
                    if (matched.size() >= count) {
                        break;
                    }
                }
            }
            return matched;
        }

        private static long parseSeq(String entryId) {
            if (!StringUtils.hasText(entryId)) {
                return 0L;
            }
            String trimmed = entryId.trim();
            int dash = trimmed.indexOf('-');
            String head = dash >= 0 ? trimmed.substring(0, dash) : trimmed;
            try {
                return Long.parseLong(head);
            } catch (NumberFormatException ex) {
                return 0L;
            }
        }
    }

}
