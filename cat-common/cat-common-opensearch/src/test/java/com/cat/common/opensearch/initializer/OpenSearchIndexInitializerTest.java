package com.cat.common.opensearch.initializer;

import com.cat.common.opensearch.spi.IndexConfigurable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.opensearch.client.opensearch.OpenSearchClient;
import org.opensearch.client.opensearch.indices.CreateIndexRequest;
import org.opensearch.client.opensearch.indices.CreateIndexResponse;
import org.opensearch.client.opensearch.indices.OpenSearchIndicesClient;
import org.opensearch.client.transport.endpoints.BooleanResponse;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.DefaultApplicationArguments;

import java.io.IOException;
import java.util.function.Function;
import java.util.stream.Stream;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * OpenSearchIndexInitializer L1 单元测试
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("OpenSearchIndexInitializer 索引初始化器单元测试")
class OpenSearchIndexInitializerTest {

    @Mock
    private OpenSearchClient client;

    @Mock
    private OpenSearchIndicesClient indicesClient;

    @Mock
    private ObjectProvider<IndexConfigurable> indexConfigurables;

    @Test
    @DisplayName("应创建不存在的索引、跳过已存在索引，并在单个失败时继续处理不阻断启动")
    @SuppressWarnings("unchecked")
    void runShouldCreateMissingSkipExistingAndIsolateFailures() throws Exception {
        IndexConfigurable broken = () -> {
            throw new IllegalStateException("mock config error");
        };
        IndexConfigurable existing = () -> new CreateIndexRequest.Builder().index("idx_existing").build();
        IndexConfigurable missing = () -> new CreateIndexRequest.Builder().index("idx_new").build();
        IndexConfigurable empty = () -> null;

        when(indexConfigurables.orderedStream()).thenReturn(Stream.of(broken, empty, existing, missing));
        when(client.indices()).thenReturn(indicesClient);
        when(indicesClient.exists(any(Function.class)))
                .thenReturn(new BooleanResponse(true), new BooleanResponse(false));
        when(indicesClient.create(any(CreateIndexRequest.class)))
                .thenReturn(mock(CreateIndexResponse.class));

        OpenSearchIndexInitializer initializer = new OpenSearchIndexInitializer(client, indexConfigurables);
        initializer.run(new DefaultApplicationArguments());

        verify(indicesClient, times(2)).exists(any(Function.class));
        verify(indicesClient, times(1)).create(any(CreateIndexRequest.class));
    }

    @Test
    @DisplayName("无索引配置或连接异常时应安全返回不抛异常")
    @SuppressWarnings("unchecked")
    void runShouldHandleEmptyConfigsAndIoExceptionGracefully() throws Exception {
        when(indexConfigurables.orderedStream()).thenReturn(Stream.empty());
        OpenSearchIndexInitializer initializer = new OpenSearchIndexInitializer(client, indexConfigurables);
        initializer.run(new DefaultApplicationArguments());
        verify(client, never()).indices();

        IndexConfigurable failingIo = () -> new CreateIndexRequest.Builder().index("idx_io").build();
        when(indexConfigurables.orderedStream()).thenReturn(Stream.of(failingIo));
        when(client.indices()).thenReturn(indicesClient);
        when(indicesClient.exists(any(Function.class))).thenThrow(new IOException("connection refused"));

        initializer.run(new DefaultApplicationArguments());
        verify(indicesClient, never()).create(any(CreateIndexRequest.class));
    }

}
