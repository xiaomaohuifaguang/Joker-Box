package com.cat.simple.ai.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.cat.common.model.page.PageQuery;
import com.cat.simple.ai.model.entity.AiProviderDO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * AI 供应商数据访问层
 */
@Mapper
public interface AiProviderMapper extends BaseMapper<AiProviderDO> {

    IPage<AiProviderDO> selectProviderPage(Page<AiProviderDO> page, @Param("param") PageQuery param);

}
