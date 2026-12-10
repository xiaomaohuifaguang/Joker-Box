package com.cat.simple.ai.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.cat.common.model.page.PageQuery;
import com.cat.simple.ai.model.entity.AiChannelDO;
import com.cat.simple.ai.model.entity.AiChannelDetail;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * AI 模型渠道数据访问层
 */
@Mapper
public interface AiChannelMapper extends BaseMapper<AiChannelDO> {

    IPage<AiChannelDetail> selectChannelPage(Page<AiChannelDetail> page, @Param("param") PageQuery param);

    AiChannelDetail selectChannelDetailById(@Param("id") Integer id);

}
