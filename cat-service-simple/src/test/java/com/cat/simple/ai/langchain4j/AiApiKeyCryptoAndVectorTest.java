package com.cat.simple.ai.langchain4j;

import com.cat.common.exception.BaseBusinessException;
import com.cat.simple.ai.config.AiProperties;
import com.cat.simple.ai.enums.ModelType;
import com.cat.simple.ai.langchain4j.vector.VectorService;
import com.cat.simple.ai.model.entity.AiResolvedModel;
import com.cat.simple.ai.service.AiModelService;
import com.cat.simple.ai.util.AiApiKeyCrypto;
import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.model.output.Response;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * AiApiKeyCrypto、ModelBuilder 与 VectorService L1 单元测试
 */
@DisplayName("AI 密钥加解密、模型构建器与向量服务单元测试")
class AiApiKeyCryptoAndVectorTest {

    @Test
    @DisplayName("AiApiKeyCrypto 应支持 AES-CBC 双向加解密、历史明文兜底与脱敏展示")
    void cryptoShouldEncryptDecryptMaskAndFallbackPlaintext() {
        AiProperties props = new AiProperties();
        props.setAesKey("joker-box-aes-key");
        AiApiKeyCrypto crypto = new AiApiKeyCrypto(props);

        assertThat(crypto.encrypt("  ")).isNull();
        assertThat(crypto.decrypt(null)).isNull();

        String cipher = crypto.encrypt("sk-1234567890abcdef");
        assertThat(cipher).isNotBlank().isNotEqualTo("sk-1234567890abcdef");
        assertThat(crypto.decrypt(cipher)).isEqualTo("sk-1234567890abcdef");
        assertThat(crypto.decryptAndMask(cipher)).isEqualTo("sk***************ef");

        // 历史明文兜底 & 短密钥固定掩码
        assertThat(crypto.decrypt("not-base64!!!")).isEqualTo("not-base64!!!");
        assertThat(AiApiKeyCrypto.mask("1234")).isEqualTo("****");
        assertThat(AiApiKeyCrypto.mask(" ")).isNull();
    }

    @Test
    @DisplayName("ModelBuilder 应校验必填配置并正确构造同步对话、流式对话与向量模型")
    void modelBuilderShouldValidateAndBuildOpenAiModels() {
        ModelBuilder builder = new ModelBuilder(new AiProperties());

        assertThatThrownBy(() -> builder.makeChatModel(null))
                .isInstanceOf(BaseBusinessException.class);
        assertThatThrownBy(() -> builder.makeChatModel(new AiResolvedModel().setApiKey("sk").setModel("gpt-4o")))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessageContaining("Base URL");
        assertThatThrownBy(() -> builder.makeChatModel(new AiResolvedModel().setBaseUrl("https://api.example.com/v1").setModel("gpt-4o")))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessageContaining("API Key");
        assertThatThrownBy(() -> builder.makeChatModel(new AiResolvedModel().setBaseUrl("https://api.example.com/v1").setApiKey("sk")))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessageContaining("模型标识");

        AiResolvedModel valid = new AiResolvedModel()
                .setBaseUrl("https://api.example.com/v1")
                .setApiKey("sk-test-key")
                .setModel("bge-m3")
                .setDimension(1024);

        assertThat(builder.makeChatModel(valid)).isNotNull();
        assertThat(builder.makeStreamingChatModel(valid)).isNotNull();
        assertThat(builder.makeEmbeddingModel(valid)).isNotNull();
    }

    @Test
    @DisplayName("VectorService 应校验空白文本、加载默认 EMBEDDING 模型并返回浮点向量")
    void vectorServiceShouldEmbedTextWithDefaultEmbeddingModel() {
        ModelBuilder modelBuilder = mock(ModelBuilder.class);
        AiModelService aiModelService = mock(AiModelService.class);
        EmbeddingModel embeddingModel = mock(EmbeddingModel.class);
        VectorService vectorService = new VectorService(modelBuilder, aiModelService);

        assertThatThrownBy(() -> vectorService.vector("  "))
                .isInstanceOf(BaseBusinessException.class)
                .hasMessage("待向量化文本不能为空");

        AiResolvedModel resolved = new AiResolvedModel().setModel("bge-m3").setBaseUrl("http://x").setApiKey("sk");
        when(aiModelService.resolveDefaultModel(ModelType.EMBEDDING)).thenReturn(resolved);
        when(modelBuilder.makeEmbeddingModel(resolved)).thenReturn(embeddingModel);
        when(embeddingModel.embed("你好世界"))
                .thenReturn(Response.from(Embedding.from(new float[]{0.1f, 0.2f, 0.3f})));

        List<Float> vector = vectorService.vector("你好世界");
        assertThat(vector).containsExactly(0.1f, 0.2f, 0.3f);
    }

}
