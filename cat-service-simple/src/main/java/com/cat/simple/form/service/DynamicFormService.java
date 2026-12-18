package com.cat.simple.form.service;

import com.cat.common.model.page.PageResult;
import com.cat.simple.form.field.model.FieldTypeDescriptor;
import com.cat.simple.form.model.dto.CustomFieldActionDTO;
import com.cat.simple.form.model.dto.DynamicFormCreateDTO;
import com.cat.simple.form.model.dto.DynamicFormQueryDTO;
import com.cat.simple.form.model.dto.DynamicFormUpdateDTO;
import com.cat.simple.form.model.dto.FormDataSubmitDTO;
import com.cat.simple.form.model.vo.DynamicFormFieldVO;
import com.cat.simple.form.model.vo.DynamicFormInstanceVO;
import com.cat.simple.form.model.vo.DynamicFormPublishedVersionVO;
import com.cat.simple.form.model.vo.DynamicFormVO;

import java.util.List;

/**
 * 动态表单与表单实例核心业务接口（同时向流程域暴露内部只读/写入边界）
 */
public interface DynamicFormService {

    /**
     * 新增动态表单草稿（保存分组、字段与联动规则）
     */
    String add(DynamicFormCreateDTO dto);

    /**
     * 删除草稿态动态表单（仅创建人本人或管理员可操作，级联清理全版本快照）
     */
    void delete(String id);

    /**
     * 修改草稿态或停用态动态表单（仅创建人本人或管理员可操作，覆写 DRAFT 快照）
     */
    void update(DynamicFormUpdateDTO dto);

    /**
     * 查询动态表单详情（已发布或已停用状态支持按 {@code version} 查看历史快照，默认不解析动态默认值）
     */
    DynamicFormVO info(String id, String version);

    /**
     * 查询动态表单详情（{@code resolveDefault = true} 时解析动态默认值写回 {@code defaultValue} 并水合 {@code displayValue} / {@code displaySummary}）
     */
    DynamicFormVO info(String id, String version, boolean resolveDefault);

    /**
     * 查询全部已注册字段类型元数据（含 19 种基础字段与所有 {@code CUSTOM} 组件）
     */
    List<FieldTypeDescriptor> listFieldTypes();

    /**
     * 执行自定义组件字段通用后端动作（路由至对应 {@code AbstractCustomFieldHandler.handleAction}）
     */
    Object executeCustomAction(CustomFieldActionDTO dto);

    /**
     * 分页查询动态表单列表（通过 {@code UserService} 批量回填创建人昵称）
     */
    PageResult<DynamicFormVO> queryPage(DynamicFormQueryDTO query);

    /**
     * 发布动态表单（7 步全量校验、生成新数字版本快照、写入发布历史并返回新版本号）
     */
    String deploy(String formId);

    /**
     * 停用已发布动态表单（将当前发布版本回拷为 DRAFT 供继续编辑）
     */
    void stop(String formId);

    /**
     * 提交表单填报数据（强校验全部字段与联动规则，返回表单实例 ID）
     */
    String submit(FormDataSubmitDTO dto);

    /**
     * 保存/局部更新表单实例数据（供流程节点等内部调用，自动裁剪未知键并返回实例 ID）
     */
    String saveFormData(FormDataSubmitDTO dto, String userId);

    /**
     * 查询已发布表单及其历史发布版本（按数字版本号降序）
     */
    List<DynamicFormPublishedVersionVO> publishedForms(String formId);

    /**
     * 分页查询表单实例列表
     */
    PageResult<DynamicFormInstanceVO> queryPageInstance(DynamicFormQueryDTO query);

    /**
     * 查询表单实例详情（含对应版本表单结构、联动规则及各字段当前填报值）
     */
    DynamicFormVO infoInstance(String formInstanceId);

    /**
     * 校验已发布表单与指定版本真实存在且非 DRAFT（供流程绑定等内部调用）
     */
    void assertPublishedVersionExists(String formId, String formVersion);

    /**
     * 查询指定表单与版本的全部字段定义（按 sort 升序，供流程等内部调用）
     */
    List<DynamicFormFieldVO> listFieldsByVersion(String formId, String version);

    /**
     * 查询表单实例的全部字段定义及其当前值（按 sort 升序，供流程等内部调用）
     */
    List<DynamicFormFieldVO> listFieldInstances(String formInstanceId);

    /**
     * 按表单字段定义评估条件表达式（支持 {@code fieldId} 与 {@code fieldId.subKey}，供流程网关跨域委托调用）
     *
     * @return 命中字段定义并完成比较时返回对应布尔结果；字段未在指定表单版本中定义时返回 {@code null} 供调用方降级
     */
    Boolean evaluateFieldCondition(String formId, String formVersion,
                                   String fieldPath, Object actualValue,
                                   String operator, Object expectedValue);

    /**
     * 按表单字段定义校验条件配置合法性（供流程网关保存/发布前跨域委托调用）
     */
    void validateFieldCondition(String formId, String formVersion,
                                String fieldPath, String operator, Object targetValue);

}
