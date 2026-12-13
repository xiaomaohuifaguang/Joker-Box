package com.cat.simple.form.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.cat.simple.form.model.entity.DynamicFormLinkageNodeDO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 动态表单联动条件节点 Mapper（{@code cat_dynamic_form_linkage_node}）
 */
@Mapper
public interface DynamicFormLinkageNodeMapper extends BaseMapper<DynamicFormLinkageNodeDO> {

    /**
     * 物理删除指定表单与版本的联动节点（{@code version} 为空时删除全部节点）
     */
    int deletePhysicsByFormIdAndVersion(@Param("formId") String formId, @Param("version") String version);

}
