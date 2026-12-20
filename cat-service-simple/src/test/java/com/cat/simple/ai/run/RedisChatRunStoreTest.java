package com.cat.simple.ai.run;

import com.cat.common.exception.BaseBusinessException;
import com.cat.simple.ai.constant.AiConstants;
import com.cat.simple.ai.model.vo.ChatActiveRunVO;
import com.cat.simple.ai.model.vo.ChatStoppedVO;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.redisson.api.RBucket;
import org.redisson.api.RMap;
import org.redisson.api.RStream;
import org.redisson.api.RTopic;
import org.redisson.api.RedissonClient;
import org.redisson.api.listener.MessageListener;
import org.redisson.api.stream.StreamAddArgs;
import org.redisson.api.stream.StreamMessageId;
import org.redisson.api.stream.StreamReadArgs;
import org.redisson.client.codec.StringCodec;
import org.springframework.beans.factory.ObjectProvider;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("RedisChatRunStore 集群协作与降级单元测试")
class RedisChatRunStoreTest {

    @Mock
    private ObjectProvider<RedissonClient> redissonProvider;
    @Mock
    private RedissonClient redissonClient;

    private final ObjectMapper objectMapper = JsonMapper.builder().findAndAddModules().build();

    @Test
    @DisplayName("未装配 RedissonClient 时应自动降级至 InMemoryChatRunStore 并完整支持并发控制、流读写与停止广播")
    void shouldFallbackToInMemoryWhenRedissonUnavailable() {
        when(redissonProvider.getIfAvailable()).thenReturn(null);
        RedisChatRunStore store = new RedisChatRunStore(redissonProvider, objectMapper, "joker-box");

        ChatActiveRunVO s1 = new ChatActiveRunVO()
                .setSessionId("s-1").setRunId("r-1").setMessageId("m-1").setTitle("会话1").setStartTime(LocalDateTime.now());
        ChatActiveRunVO s2 = new ChatActiveRunVO()
                .setSessionId("s-2").setRunId("r-2").setMessageId("m-2").setTitle("会话2").setStartTime(LocalDateTime.now());

        assertThat(store.tryAcquireSessionRun("s-1", "u1", s1, "n1", 1, Duration.ofSeconds(45))).isTrue();
        // 同会话并发占位应返回 false
        assertThat(store.tryAcquireSessionRun("s-1", "u1", s1, "n1", 2, Duration.ofSeconds(45))).isFalse();
        // 超过单用户并发上限应抛业务异常
        assertThatThrownBy(() -> store.tryAcquireSessionRun("s-2", "u1", s2, "n1", 1, Duration.ofSeconds(45)))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessageContaining("上限");

        String e1 = store.appendEvent("r-1", ChatRunEvent.content("你好"));
        String e2 = store.appendEvent("r-1", ChatRunEvent.done());
        assertThat(store.hasStream("r-1")).isTrue();
        assertThat(store.readEvents("r-1", null, 10, Duration.ZERO)).hasSize(2);
        assertThat(store.readEvents("r-1", e1, 10, Duration.ZERO))
                .extracting(ChatRunStreamEntry::entryId)
                .containsExactly(e2);

        AtomicReference<String> receivedCancel = new AtomicReference<>();
        store.subscribeCancel((sid, rid) -> receivedCancel.set(sid + ":" + rid));
        store.publishCancel("s-1", "r-1");
        assertThat(receivedCancel.get()).isEqualTo("s-1:r-1");

        assertThat(store.tryClaimFinalize("r-1", "DONE")).isTrue();
        assertThat(store.tryClaimFinalize("r-1", "STOPPED")).isFalse();

        store.releaseSessionRun("s-1", "u1", "r-1");
        assertThat(store.getActiveRunId("s-1")).isNull();
        assertThat(store.listActiveRuns("u1")).isEmpty();
    }

    @Test
    @DisplayName("装配 RedissonClient 时应按服务前缀与有限 TTL 操作 Stream、Bucket、Map 与 Cancel Topic")
    @SuppressWarnings("unchecked")
    void shouldUseRedissonWithServicePrefixAndFiniteTtl() {
        when(redissonProvider.getIfAvailable()).thenReturn(redissonClient);
        RedisChatRunStore store = new RedisChatRunStore(redissonProvider, objectMapper, "joker-box");

        assertThat(store.buildKey(AiConstants.CHAT_RUN_STREAM, "r-1"))
                .isEqualTo("joker-box:ai:chat:run:stream:r-1");
        assertThat(RedisChatRunStore.parseStreamMessageId(null)).isEqualTo(new StreamMessageId(0, 0));
        assertThat(RedisChatRunStore.parseStreamMessageId("1766246400000-3"))
                .isEqualTo(new StreamMessageId(1766246400000L, 3L));
        assertThat(RedisChatRunStore.parseStreamMessageId("invalid")).isEqualTo(new StreamMessageId(0, 0));

        // 1. Stream 写入与读取
        RStream<String, String> stream = mock(RStream.class);
        when(redissonClient.<String, String>getStream("joker-box:ai:chat:run:stream:r-1", StringCodec.INSTANCE))
                .thenReturn(stream);
        when(stream.add(any(StreamAddArgs.class))).thenReturn(new StreamMessageId(100L, 0L));
        String addedId = store.appendEvent("r-1", ChatRunEvent.content("增量文本"));
        assertThat(addedId).isEqualTo("100-0");
        verify(stream).expire(AiConstants.CHAT_RUN_STREAM.ttl());

        Map<StreamMessageId, Map<String, String>> rawRead = new LinkedHashMap<>();
        rawRead.put(new StreamMessageId(100L, 0L), Map.of("t", ChatRunEvent.TYPE_CONTENT, "p", "增量文本"));
        when(stream.read(any(StreamReadArgs.class))).thenReturn(rawRead);
        List<ChatRunStreamEntry> entries = store.readEvents("r-1", null, 50, Duration.ofSeconds(1));
        assertThat(entries).hasSize(1);
        assertThat(entries.getFirst().entryId()).isEqualTo("100-0");
        assertThat(entries.getFirst().event().payload()).isEqualTo("增量文本");

        when(stream.isExists()).thenReturn(true);
        store.shortenStreamTtl("r-1", Duration.ofSeconds(60));
        verify(stream).expire(Duration.ofSeconds(60));

        // 2. Bucket 租约、取消标记、终态门闩与停止标记均须设置有限 TTL
        RBucket<String> leaseBucket = mock(RBucket.class);
        when(redissonClient.<String>getBucket("joker-box:ai:chat:run:lease:r-1", StringCodec.INSTANCE))
                .thenReturn(leaseBucket);
        store.renewLease("r-1", "node-a", Duration.ofSeconds(45));
        verify(leaseBucket).set("node-a", Duration.ofSeconds(45));

        RBucket<String> stoppedBucket = mock(RBucket.class);
        when(redissonClient.<String>getBucket("joker-box:ai:chat:run:stopped:r-1", StringCodec.INSTANCE))
                .thenReturn(stoppedBucket);
        ChatStoppedVO stoppedVO = new ChatStoppedVO()
                .setSessionId("s-1").setMessageId("m-1").setParentMessageId("u-1").setRunId("r-1").setSessionDeleted(true);
        store.saveStoppedMarker("r-1", stoppedVO);
        verify(stoppedBucket).set(any(String.class), eq(AiConstants.CHAT_RUN_STOPPED.ttl()));

        // 3. RTopic 跨节点取消广播与订阅
        RTopic topic = mock(RTopic.class);
        when(redissonClient.getTopic("joker-box:ai:chat:run:cancel", StringCodec.INSTANCE)).thenReturn(topic);
        when(topic.addListener(eq(String.class), any(MessageListener.class))).thenReturn(99);
        AtomicReference<String> cancelCaught = new AtomicReference<>();
        store.subscribeCancel((sid, rid) -> cancelCaught.set(sid + "/" + rid));
        ArgumentCaptor<MessageListener<String>> listenerCaptor = ArgumentCaptor.forClass(MessageListener.class);
        verify(topic).addListener(eq(String.class), listenerCaptor.capture());
        listenerCaptor.getValue().onMessage("joker-box:ai:chat:run:cancel", "{\"sessionId\":\"s-1\",\"runId\":\"r-1\"}");
        assertThat(cancelCaught.get()).isEqualTo("s-1/r-1");

        store.publishCancel("s-1", "r-1");
        verify(topic).publish(any(String.class));

        store.destroy();
        verify(topic).removeListener(99);

        // 4. 用户活跃 Map 与会话占位锁
        RMap<String, String> userMap = mock(RMap.class);
        when(redissonClient.<String, String>getMap("joker-box:ai:chat:user:runs:u1", StringCodec.INSTANCE))
                .thenReturn(userMap);
        when(userMap.readAllMap()).thenReturn(Map.of());
        RBucket<String> activeBucket = mock(RBucket.class);
        when(redissonClient.<String>getBucket("joker-box:ai:chat:session:active:s-1", StringCodec.INSTANCE))
                .thenReturn(activeBucket);
        when(activeBucket.setIfAbsent("r-1", AiConstants.CHAT_SESSION_ACTIVE.ttl())).thenReturn(true);
        ChatActiveRunVO summary = new ChatActiveRunVO().setSessionId("s-1").setRunId("r-1").setMessageId("m-1");
        assertThat(store.tryAcquireSessionRun("s-1", "u1", summary, "node-a", 3, Duration.ofSeconds(45))).isTrue();
        verify(userMap).expire(AiConstants.CHAT_USER_RUNS.ttl());
    }

}
