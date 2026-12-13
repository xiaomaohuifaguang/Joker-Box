package com.cat.simple.form.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.cat.common.model.page.PageQuery;
import com.cat.simple.form.model.entity.DynamicFormDO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 动态表单主表 Mapper（{@code cat_dynamic_form}）
 */
@Mapper
public interface DynamicFormMapper extends BaseMapper<DynamicFormDO> {

    /**
     * 分页查询动态表单列表
     */
    IPage<DynamicFormDO> selectFormPage(IPage<DynamicFormDO> page, @Param("query") PageQuery query);

}
