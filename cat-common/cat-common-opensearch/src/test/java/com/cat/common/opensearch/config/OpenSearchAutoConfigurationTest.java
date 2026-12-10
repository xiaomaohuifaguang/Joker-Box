package com.cat.common.opensearch.config;

import com.cat.common.opensearch.OpenSearchService;
import com.cat.common.opensearch.initializer.OpenSearchIndexInitializer;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.hc.core5.http.HttpHost;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.opensearch.client.opensearch.OpenSearchClient;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * OpenSearchAutoConfiguration L1 离线自动装配测试
 */
@DisplayName("OpenSearchAutoConfiguration 自动装配单元测试")
class OpenSearchAutoConfigurationTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(OpenSearchAutoConfiguration.class));

    @Test
    @DisplayName("cat.opensearch.enabled=false 时应完全跳过自动装配")
    void shouldBackOffWhenDisabled() {
        contextRunner
                .withPropertyValues("cat.opensearch.enabled=false")
                .run(context -> {
                    assertThat(context).doesNotHaveBean(OpenSearchClient.class);
                    assertThat(context).doesNotHaveBean(OpenSearchService.class);
                    assertThat(context).doesNotHaveBean(OpenSearchIndexInitializer.class);
                });
    }

    @Test
    @DisplayName("默认启用时应装配全部核心 Bean，并支持关闭启动索引初始化器与开启 TLS 跳过")
    void shouldRegisterAllBeansAndRespectStartupInitFlag() {
        contextRunner
                .withPropertyValues(
                        "cat.opensearch.host=127.0.0.1",
                        "cat.opensearch.port=9200",
                        "cat.opensearch.username=admin",
                        "cat.opensearch.password=secret",
                        "cat.opensearch.index-prefix=joker-box_dev_",
                        "cat.opensearch.insecure-skip-tls-verify=true",
                        "cat.opensearch.init-indices-on-startup=false"
                )
                .run(context -> {
                    assertThat(context).hasSingleBean(OpenSearchClient.class);
                    assertThat(context).hasSingleBean(OpenSearchService.class);
                    assertThat(context).hasBean("openSearchTransportShutdownHook");
                    assertThat(context).doesNotHaveBean(OpenSearchIndexInitializer.class);
                    assertThat(context.getBean(OpenSearchService.class).makeIndexName("post"))
                            .isEqualTo("joker-box_dev_post");
                });

        contextRunner
                .withPropertyValues("cat.opensearch.uris[0]=http://127.0.0.1:9200")
                .run(context -> assertThat(context).hasSingleBean(OpenSearchIndexInitializer.class));
    }

    @Test
    @DisplayName("节点解析应优先使用 uris 并对非法/空白地址快速失败")
    void resolveHttpHostsShouldHandleUrisAndValidateHost() {
        OpenSearchProperties multiNode = new OpenSearchProperties();
        multiNode.setUris(List.of("https://node1.local:9200", "http://node2.local"));
        HttpHost[] hosts = OpenSearchAutoConfiguration.resolveHttpHosts(multiNode);
        assertThat(hosts).hasSize(2);
        assertThat(hosts[0]).isEqualTo(new HttpHost("https", "node1.local", 9200));
        assertThat(hosts[1]).isEqualTo(new HttpHost("http", "node2.local", 80));

        OpenSearchProperties invalidUri = new OpenSearchProperties();
        invalidUri.setUris(List.of("not-a-valid-host"));
        assertThatThrownBy(() -> OpenSearchAutoConfiguration.resolveHttpHosts(invalidUri))
                .isInstanceOf(IllegalStateException.class);

        OpenSearchProperties blankHost = new OpenSearchProperties();
        blankHost.setHost("   ");
        assertThatThrownBy(() -> OpenSearchAutoConfiguration.resolveHttpHosts(blankHost))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("专用 ObjectMapper 应统一按 yyyy-MM-dd HH:mm:ss 序列化并兼容多格式时间反序列化")
    void objectMapperShouldSerializeAndDeserializeMultipleDateTimeFormats() throws Exception {
        ObjectMapper om = OpenSearchAutoConfiguration.createOpenSearchObjectMapper();
        SampleDoc doc = new SampleDoc();
        doc.setCreateTime(LocalDateTime.of(2026, 5, 24, 18, 30, 15));

        String json = om.writeValueAsString(doc);
        assertThat(json).contains("\"createTime\":\"2026-05-24 18:30:15\"").doesNotContain("ignoredNull");

        SampleDoc fromStandard = om.readValue("{\"createTime\":\"2026-05-24 18:30:15\",\"extraField\":1}", SampleDoc.class);
        SampleDoc fromIso = om.readValue("{\"createTime\":\"2026-05-24T18:30:15.123\"}", SampleDoc.class);
        SampleDoc fromEpoch = om.readValue("{\"createTime\":1700000000000}", SampleDoc.class);

        assertThat(fromStandard.getCreateTime()).isEqualTo(LocalDateTime.of(2026, 5, 24, 18, 30, 15));
        assertThat(fromIso.getCreateTime()).isEqualTo(LocalDateTime.of(2026, 5, 24, 18, 30, 15, 123_000_000));
        assertThat(fromEpoch.getCreateTime()).isNotNull();
    }

    static class SampleDoc {
        private LocalDateTime createTime;
        private String ignoredNull;

        public LocalDateTime getCreateTime() {
            return createTime;
        }

        public void setCreateTime(LocalDateTime createTime) {
            this.createTime = createTime;
        }

        public String getIgnoredNull() {
            return ignoredNull;
        }

        public void setIgnoredNull(String ignoredNull) {
            this.ignoredNull = ignoredNull;
        }
    }

}
