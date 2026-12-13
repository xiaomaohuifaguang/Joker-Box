package com.cat.simple.process.engine.bpmn;

import com.cat.common.exception.BaseBusinessException;
import lombok.RequiredArgsConstructor;
import org.flowable.bpmn.model.BpmnModel;
import org.flowable.engine.RepositoryService;
import org.flowable.engine.repository.ProcessDefinition;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * Flowable {@link BpmnModel} 统一查询封装
 */
@Component
@RequiredArgsConstructor
public class BpmnModelGetter {

    private final ObjectProvider<RepositoryService> repositoryServiceProvider;

    public BpmnModel getBpmnModel(String processDefinitionId) {
        BpmnModel model = requireRepositoryService().getBpmnModel(processDefinitionId);
        if (model == null) {
            throw new BaseBusinessException("流程模型不存在: " + processDefinitionId);
        }
        return model;
    }

    public BpmnModel getBpmnModel(String processKey, String version) {
        return getBpmnModel(processKey, parseVersion(version));
    }

    public BpmnModel getBpmnModel(String processKey, int version) {
        ProcessDefinition definition = requireRepositoryService().createProcessDefinitionQuery()
                .processDefinitionKey(processKey)
                .processDefinitionVersion(version)
                .singleResult();
        if (definition == null) {
            throw new BaseBusinessException("Flowable 流程定义不存在: key=" + processKey + ", version=" + version);
        }
        return getBpmnModel(definition.getId());
    }

    /**
     * 按流程 Key 与版本号查询 Flowable {@link ProcessDefinition}
     */
    public ProcessDefinition getDeployedDefinition(String processKey, String version) {
        ProcessDefinition definition = requireRepositoryService().createProcessDefinitionQuery()
                .processDefinitionKey(processKey)
                .processDefinitionVersion(parseVersion(version))
                .singleResult();
        if (definition == null) {
            throw new BaseBusinessException("Flowable 流程定义不存在: key=" + processKey + ", version=" + version);
        }
        return definition;
    }

    private int parseVersion(String version) {
        try {
            return Integer.parseInt(version);
        } catch (NumberFormatException e) {
            throw new BaseBusinessException("非法流程版本号: " + version);
        }
    }

    private RepositoryService requireRepositoryService() {
        RepositoryService service = repositoryServiceProvider.getIfAvailable();
        if (service == null) {
            throw new BaseBusinessException("Flowable 流程引擎未启用");
        }
        return service;
    }

}
