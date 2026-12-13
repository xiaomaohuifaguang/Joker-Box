package com.cat.simple.form.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.cat.simple.form.model.entity.DynamicFormFieldDO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 动态表单字段定义 Mapper（{@code cat_dynamic_form_field}）
 */
@Mapper
public interface DynamicFormFieldMapper extends BaseMapper<DynamicFormFieldDO> {

    /**
     * 物理删除指定表单与版本的字段（{@code version} 为空时删除该表单全部字段）
     */
    int deletePhysicsByFormIdAndVersion(@Param("formId") String formId, @Param("version") String version);

    /**
     * 将源版本字段快照完整复制到目标版本（含 {@code props} 扩展配置列）
     */
    int copyVersion(@Param("formId") String formId,
                    @Param("sourceVersion") String sourceVersion,
                    @Param("targetVersion") String targetVersion);

}
