package com.cat.simple.ai.langchain4j.vector;

import com.cat.common.exception.BaseBusinessException;
import com.cat.simple.ai.enums.ModelType;
import com.cat.simple.ai.langchain4j.ModelBuilder;
import com.cat.simple.ai.model.entity.AiResolvedModel;
import com.cat.simple.ai.service.AiModelService;
import dev.langchain4j.model.embedding.EmbeddingModel;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.List;

/**
 * 文本向量化服务（使用当前绑定的默认 EMBEDDING 模型将文本转为浮点向量）
 */
@Component
@RequiredArgsConstructor
public class VectorService {

    private final ModelBuilder modelBuilder;
    private final AiModelService aiModelService;

    /**
     * 将输入文本转为向量表示
     *
     * @param text 待向量化文本（非空）
     * @return 浮点向量列表
     */
    public List<Float> vector(String text) {
        if (!StringUtils.hasText(text)) {
            throw new BaseBusinessException("待向量化文本不能为空");
        }
        AiResolvedModel resolvedModel = aiModelService.resolveDefaultModel(ModelType.EMBEDDING);
        EmbeddingModel embeddingModel = modelBuilder.makeEmbeddingModel(resolvedModel);
        return embeddingModel.embed(text).content().vectorAsList();
    }

}
