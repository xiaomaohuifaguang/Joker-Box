package com.cat.simple.process.engine.bpmn;

import com.cat.simple.process.model.entity.ProcessDefinitionFormDO;
import com.cat.simple.process.model.entity.ProcessNodeFieldPermissionDO;
import com.cat.simple.process.model.vo.ProcessGatewayConditionVO;
import org.flowable.bpmn.model.BpmnModel;

import java.util.List;

/**
 * 画布构建 BPMN 产物封装（同时承载模型、XML 与解析出的派生配置）
 */
public record BpmnBuildResult(
        BpmnModel bpmnModel,
        String xmlStr,
        List<ProcessGatewayConditionVO> gatewayConditions,
        List<ProcessDefinitionFormDO> nodeFormBindings,
        List<ProcessNodeFieldPermissionDO> nodeFieldPermissions
) {
}
