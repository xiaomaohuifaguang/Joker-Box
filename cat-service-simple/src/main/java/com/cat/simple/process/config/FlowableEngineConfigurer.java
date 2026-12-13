package com.cat.simple.process.config;

import com.cat.simple.process.engine.approval.ApprovalUserTaskParseHandler;
import com.cat.simple.process.engine.listener.NodeRoundEventListener;
import com.cat.simple.process.engine.listener.ProcessInstanceEndListener;
import lombok.RequiredArgsConstructor;
import org.flowable.common.engine.api.delegate.event.FlowableEngineEventType;
import org.flowable.common.engine.api.delegate.event.FlowableEventListener;
import org.flowable.engine.parse.BpmnParseHandler;
import org.flowable.spring.SpringProcessEngineConfiguration;
import org.flowable.spring.boot.EngineConfigurationConfigurer;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Flowable 流程引擎定制配置
 * <p>
 * 仅在 {@code flowable.process.enabled=true}（默认开启，测试环境关闭）时生效：
 * 向引擎注册自定义 BPMN Pre-parse 处理器及全局事件监听器（合并已有监听器而非覆盖）。
 * </p>
 */
@Configuration
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "flowable.process", name = "enabled", havingValue = "true", matchIfMissing = true)
public class FlowableEngineConfigurer {

    private final NodeRoundEventListener nodeRoundEventListener;
    private final ProcessInstanceEndListener processInstanceEndListener;

    @Bean
    public EngineConfigurationConfigurer<SpringProcessEngineConfiguration> catProcessEngineConfigurer() {
        return configuration -> {
            List<BpmnParseHandler> handlers = new ArrayList<>();
            if (configuration.getPreBpmnParseHandlers() != null) {
                handlers.addAll(configuration.getPreBpmnParseHandlers());
            }
            handlers.add(new ApprovalUserTaskParseHandler());
            configuration.setPreBpmnParseHandlers(handlers);

            Map<String, List<FlowableEventListener>> typed = new HashMap<>();
            if (configuration.getTypedEventListeners() != null) {
                configuration.getTypedEventListeners()
                        .forEach((k, v) -> typed.put(k, new ArrayList<>(v)));
            }
            addTypedListener(typed, FlowableEngineEventType.ACTIVITY_STARTED, nodeRoundEventListener);
            addTypedListener(typed, FlowableEngineEventType.MULTI_INSTANCE_ACTIVITY_STARTED, nodeRoundEventListener);
            addTypedListener(typed, FlowableEngineEventType.PROCESS_COMPLETED, processInstanceEndListener);
            addTypedListener(typed, FlowableEngineEventType.PROCESS_COMPLETED_WITH_TERMINATE_END_EVENT, processInstanceEndListener);
            addTypedListener(typed, FlowableEngineEventType.PROCESS_CANCELLED, processInstanceEndListener);
            configuration.setTypedEventListeners(typed);
        };
    }

    private void addTypedListener(Map<String, List<FlowableEventListener>> typed,
                                  FlowableEngineEventType eventType,
                                  FlowableEventListener listener) {
        typed.computeIfAbsent(eventType.name(), k -> new ArrayList<>()).add(listener);
    }

}
