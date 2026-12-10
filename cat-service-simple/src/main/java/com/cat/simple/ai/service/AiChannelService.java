package com.cat.simple.ai.service;

import com.cat.common.model.page.PageQuery;
import com.cat.common.model.page.PageResult;
import com.cat.simple.ai.enums.ModelType;
import com.cat.simple.ai.model.dto.AiChannelCreateDTO;
import com.cat.simple.ai.model.dto.AiChannelProbeDTO;
import com.cat.simple.ai.model.dto.AiChannelUpdateDTO;
import com.cat.simple.ai.model.vo.AiChannelVO;
import com.cat.simple.ai.model.vo.AiRemoteModelVO;

import java.util.List;

/**
 * AI 模型渠道服务接口
 */
public interface AiChannelService {

    /**
     * 新增渠道（自动加密 API Key，并同步创建随渠道提交的模型列表）
     */
    Integer add(AiChannelCreateDTO dto);

    /**
     * 删除渠道（级联删除其下模型；若下属模型绑定为默认模型则阻断删除）
     */
    void delete(Integer id);

    /**
     * 修改渠道（未传 apiKey 时保留原加密密钥；按模型标识增量同步下属模型；提交后清理默认模型缓存）
     */
    void update(AiChannelUpdateDTO dto);

    /**
     * 查询渠道详情（含脱敏 API Key 与关联模型列表）
     */
    AiChannelVO info(Integer id);

    /**
     * 分页查询渠道列表（含脱敏 API Key 与供应商信息）
     */
    PageResult<AiChannelVO> queryPage(PageQuery query);

    /**
     * 测试渠道连通性（请求远端 {@code /models} 接口验证可达与鉴权）
     */
    boolean test(AiChannelProbeDTO dto);

    /**
     * 拉取远端渠道支持的模型列表（自动识别 DeepSeek/Kimi 视觉模态字段）
     */
    List<AiRemoteModelVO> fetchRemoteModels(AiChannelProbeDTO dto);

    /**
     * 按模型类型分组返回全部渠道及其下模型（无渠道的独立自定义模型归入虚拟“自定义模型”分组）
     */
    List<AiChannelVO> listByType(ModelType modelType);

}
