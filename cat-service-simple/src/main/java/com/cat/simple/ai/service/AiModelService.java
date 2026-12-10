package com.cat.simple.ai.service;

import com.cat.common.model.page.PageResult;
import com.cat.simple.ai.enums.ModelType;
import com.cat.simple.ai.model.dto.AiModelCreateDTO;
import com.cat.simple.ai.model.dto.AiModelQueryDTO;
import com.cat.simple.ai.model.dto.AiModelUpdateDTO;
import com.cat.simple.ai.model.entity.AiResolvedModel;
import com.cat.simple.ai.model.vo.AiModelVO;

import java.util.List;
import java.util.Map;

/**
 * AI 模型配置与默认模型路由服务接口
 */
public interface AiModelService {

    /**
     * 新增模型（校验模型类型，自动加密模型级 API Key）
     */
    String add(AiModelCreateDTO dto);

    /**
     * 删除模型（若当前绑定为默认模型则拒绝删除）
     */
    void delete(String id);

    /**
     * 修改模型（未传 apiKey 保留原加密密钥；事务提交后清理默认模型缓存）
     */
    void update(AiModelUpdateDTO dto);

    /**
     * 查询模型详情（返回脱敏 API Key，严禁暴露真实密钥）
     */
    AiModelVO info(String id);

    /**
     * 分页查询模型列表（默认模型置顶，返回脱敏 API Key）
     */
    PageResult<AiModelVO> queryPage(AiModelQueryDTO query);

    /**
     * 查询全部模型类型的默认模型配置（供前端配置页展示，严禁暴露真实密钥）
     */
    Map<String, AiModelVO> defaultModelSettings();

    /**
     * 绑定指定类型的默认模型（事务提交后清理默认模型缓存）
     */
    void setDefaultModel(String type, String modelId);

    /**
     * 解除指定类型的默认模型绑定（事务提交后清理默认模型缓存）
     */
    void clearDefaultModel(String type);

    /**
     * 按类型查询全部模型列表（脱敏视图）
     */
    List<AiModelVO> listByType(ModelType modelType);

    /**
     * 仅供服务端内部调用：按模型 ID 解析可执行配置（含解密后的生效 BaseUrl 与 ApiKey）
     */
    AiResolvedModel resolveModelById(String id);

    /**
     * 仅供服务端内部调用：按模型类型解析默认可执行配置（走缓存回源并在内存解密，未配置时抛出业务异常）
     */
    AiResolvedModel resolveDefaultModel(ModelType modelType);

    /**
     * 事务提交后清理全部类型的默认模型缓存（供供应商/渠道变更联动调用）
     */
    void evictDefaultModelCacheAfterCommit();

}
