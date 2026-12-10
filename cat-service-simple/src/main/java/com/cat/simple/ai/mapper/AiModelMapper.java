package com.cat.simple.ai.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.cat.simple.ai.model.dto.AiModelQueryDTO;
import com.cat.simple.ai.model.entity.AiModelDO;
import com.cat.simple.ai.model.entity.AiModelDetail;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * AI 模型数据访问层
 */
@Mapper
public interface AiModelMapper extends BaseMapper<AiModelDO> {

    IPage<AiModelDetail> selectModelPage(Page<AiModelDetail> page, @Param("param") AiModelQueryDTO param);

    AiModelDetail selectModelDetailById(@Param("id") String id);

    AiModelDetail selectDefaultByType(@Param("type") String type);

    int insertOrUpdateDefault(@Param("type") String type, @Param("modelId") String modelId);

    int selectDefaultCountByModelId(@Param("modelId") String modelId);

    int deleteDefaultByType(@Param("type") String type);

}
