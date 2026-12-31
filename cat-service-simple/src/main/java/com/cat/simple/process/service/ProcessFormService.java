package com.cat.simple.process.service;

import com.cat.simple.process.model.entity.ProcessDefinitionFormDO;
import com.cat.simple.process.model.entity.ProcessNodeFieldPermissionDO;
import com.cat.simple.process.model.vo.ProcessDefinitionFormVO;
import com.cat.simple.process.model.vo.ProcessNodeFieldPermissionVO;
import com.cat.simple.process.model.vo.TaskFormVO;

import java.util.List;
import java.util.Map;

/**
 * 流程表单与节点字段权限协同服务接口
 */
public interface ProcessFormService {

    /**
     * 覆盖保存草稿版本的全局表单绑定、节点表单绑定与节点字段权限
     */
    void saveDraftBindings(Integer processDefinitionId,
                           ProcessDefinitionFormDO globalFormBinding,
                           List<ProcessDefinitionFormDO> nodeFormBindings,
                           List<ProcessNodeFieldPermissionDO> nodeFieldPermissions,
                           String userId);

    /**
     * 查询指定版本流程定义的全局表单绑定
     */
    ProcessDefinitionFormVO getGlobalFormBinding(Integer processDefinitionId, String version);

    /**
     * 查询指定版本流程定义的节点表单绑定列表
     */
    List<ProcessDefinitionFormVO> listNodeFormBindings(Integer processDefinitionId, String version);

    /**
     * 查询指定版本流程定义的节点字段权限列表
     */
    List<ProcessNodeFieldPermissionVO> listNodeFieldPermissions(Integer processDefinitionId, String version);

    /**
     * 校验指定版本流程定义引用的动态表单版本均已发布
     */
    void validateFormBindingsForDeploy(Integer processDefinitionId, String version);

    /**
     * 渲染发起页表单（含起始节点字段权限过滤）
     */
    TaskFormVO renderStartForm(Integer processDefinitionId, String version, String startNodeId);

    /**
     * 渲染指定流程实例在指定节点（或只读全览态）的表单结构与当前填报数据
     */
    TaskFormVO renderTaskForm(Integer processInstanceId, String nodeId);

    /**
     * 渲染指定流程实例在指定节点（或只读全览态）的表单结构（复用已知定义 ID 与版本，避免重查流程实例表）
     */
    TaskFormVO renderTaskForm(Integer processInstanceId,
                              Integer processDefinitionId,
                              String processVersion,
                              String nodeId);

    /**
     * 写入或局部更新流程实例主表单数据（支持草稿暂存与审批节点提交）
     */
    void saveGlobalFormData(Integer processInstanceId,
                            Integer processDefinitionId,
                            String processVersion,
                            String nodeId,
                            Map<String, Object> globalFormData,
                            String userId);

    /**
     * 查询流程实例主表单的字段键值映射（fieldId -> value，供网关条件求值使用）
     */
    Map<String, Object> getGlobalFieldValues(Integer processInstanceId);

}
