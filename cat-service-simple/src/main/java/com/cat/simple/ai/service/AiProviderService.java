package com.cat.simple.ai.service;

import com.cat.common.model.page.PageQuery;
import com.cat.common.model.page.PageResult;
import com.cat.simple.ai.model.dto.AiProviderCreateDTO;
import com.cat.simple.ai.model.dto.AiProviderUpdateDTO;
import com.cat.simple.ai.model.vo.AiProviderVO;

/**
 * AI 供应商服务接口
 */
public interface AiProviderService {

    /**
     * 新增供应商
     */
    Integer add(AiProviderCreateDTO dto);

    /**
     * 删除供应商（级联删除其下渠道与模型；若下属模型绑定为默认模型则阻断删除）
     */
    void delete(Integer id);

    /**
     * 修改供应商（事务提交后清理默认模型缓存，防止 BaseUrl 变更后缓存滞后）
     */
    void update(AiProviderUpdateDTO dto);

    /**
     * 查询供应商详情（不存在时抛出业务异常）
     */
    AiProviderVO info(Integer id);

    /**
     * 分页查询供应商列表
     */
    PageResult<AiProviderVO> queryPage(PageQuery query);

}
