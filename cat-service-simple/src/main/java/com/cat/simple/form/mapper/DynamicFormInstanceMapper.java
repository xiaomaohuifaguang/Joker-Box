package com.cat.simple.form.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.cat.common.model.page.PageQuery;
import com.cat.simple.form.model.entity.DynamicFormInstanceDO;
import com.cat.simple.form.model.entity.DynamicFormInstanceDetail;
import com.cat.simple.form.model.vo.DynamicFormFieldVO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 动态表单实例 Mapper（{@code cat_dynamic_form_instance}）
 */
@Mapper
public interface DynamicFormInstanceMapper extends BaseMapper<DynamicFormInstanceDO> {

    /**
     * 分页查询表单实例列表（附带表单名称并过滤逻辑删除）
     */
    IPage<DynamicFormInstanceDetail> selectInstancePage(IPage<DynamicFormInstanceDetail> page,
                                                        @Param("query") PageQuery query);

    /**
     * 查询指定表单实例的全部字段定义及其当前填报值（按 sort 升序，供流程等业务域消费）
     */
    List<DynamicFormFieldVO> selectFieldInstances(@Param("formInstanceId") String formInstanceId);

}
