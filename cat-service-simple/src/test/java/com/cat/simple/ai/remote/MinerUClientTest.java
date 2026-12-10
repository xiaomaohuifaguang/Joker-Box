package com.cat.simple.ai.remote;

import com.cat.common.exception.BaseBusinessException;
import com.cat.simple.ai.config.AiProperties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

@DisplayName("MinerUClient 文档解析客户端单元测试")
class MinerUClientTest {

    @Test
    @DisplayName("parseToMarkdown 应正常发送 multipart 请求提取 Markdown 并校验异常分支")
    void parseToMarkdownShouldWorkAndValidateErrors(@TempDir Path tempDir) throws Exception {
        AiProperties props = new AiProperties();
        props.getMineru().setUrl("http://mineru.local:8000/");

        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        MinerUClient client = new MinerUClient(props, builder.build());

        assertThatThrownBy(() -> client.parseToMarkdown(null))
                .isInstanceOf(BaseBusinessException.class);
        assertThatThrownBy(() -> client.parseToMarkdown(tempDir.resolve("missing.pdf").toFile()))
                .isInstanceOf(BaseBusinessException.class);

        Path pdf = tempDir.resolve("guide.pdf");
        Files.writeString(pdf, "dummy pdf");

        server.expect(requestTo("http://mineru.local:8000/file_parse"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess(
                        "{\"results\":{\"guide\":{\"md_content\":\"# Hello MinerU\"}}}",
                        MediaType.APPLICATION_JSON));
        server.expect(requestTo("http://mineru.local:8000/file_parse"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess("{\"results\":{}}", MediaType.APPLICATION_JSON));
        server.expect(requestTo("http://mineru.local:8000/file_parse"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withServerError());

        assertThat(client.parseToMarkdown(pdf.toFile())).isEqualTo("# Hello MinerU");

        assertThatThrownBy(() -> client.parseToMarkdown(pdf.toFile()))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessageContaining("Markdown");

        assertThatThrownBy(() -> client.parseToMarkdown(pdf.toFile()))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessageContaining("文档解析服务调用失败");

        props.getMineru().setUrl(" ");
        assertThatThrownBy(() -> client.parseToMarkdown(pdf.toFile()))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessageContaining("未配置");

        server.verify();
    }

}
