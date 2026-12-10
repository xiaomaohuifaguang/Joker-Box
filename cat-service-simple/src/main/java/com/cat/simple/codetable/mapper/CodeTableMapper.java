package com.cat.simple.codetable.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.cat.simple.codetable.model.entity.CodeTableDO;
import org.apache.ibatis.annotations.Mapper;

/**
 * 码表数据访问层
 */
@Mapper
public interface CodeTableMapper extends BaseMapper<CodeTableDO> {
}
