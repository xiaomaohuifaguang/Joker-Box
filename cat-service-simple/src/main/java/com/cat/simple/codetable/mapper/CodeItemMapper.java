package com.cat.simple.codetable.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.cat.simple.codetable.model.entity.CodeItemDO;
import org.apache.ibatis.annotations.Mapper;

/**
 * 码表项数据访问层
 */
@Mapper
public interface CodeItemMapper extends BaseMapper<CodeItemDO> {
}
