package com.cat.simple.process.engine.action.handler;

import com.cat.simple.process.engine.action.AbstractTaskActionHandler;
import com.cat.simple.process.engine.back.BackEngine;
import com.cat.simple.process.engine.back.BackResult;
import com.cat.simple.process.engine.guard.ProcessGuard;
import com.cat.simple.process.engine.guard.TaskExecutionContext;
import com.cat.simple.process.engine.hook.ProcessHookDispatcher;
import com.cat.simple.process.engine.recorder.HandleInfoRecorder;
import com.cat.simple.process.enums.HandleTypeEnum;
import com.cat.simple.process.model.dto.ProcessTaskBackDTO;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 驳回/退回任务处理器
 */
@Component
public class BackTaskHandler extends AbstractTaskActionHandler<ProcessTaskBackDTO> {

    private final BackEngine backEngine;

    public BackTaskHandler(ProcessGuard guard,
                           HandleInfoRecorder recorder,
                           ProcessHookDispatcher hookDispatcher,
                           BackEngine backEngine) {
        super(guard, recorder, hookDispatcher);
        this.backEngine = backEngine;
    }

    @Override
    public Class<ProcessTaskBackDTO> requestType() {
        return ProcessTaskBackDTO.class;
    }

    @Override
    public HandleTypeEnum handleType() {
        return HandleTypeEnum.BACK;
    }

    @Override
    protected Map<String, Object> doExecute(TaskExecutionContext ctx, ProcessTaskBackDTO request, String operatorUserId) {
        guard.assertNotInAddSign(ctx.task(), "驳回");
        BackResult result = backEngine.back(ctx.task(), request, ctx.instance(), operatorUserId);
        Map<String, Object> extra = new LinkedHashMap<>();
        extra.put("targetNodeId", result.targetNodeId());
        extra.put("targetNodeName", result.targetNodeName() == null ? "" : result.targetNodeName());
        if (result.returnStrategy() != null) {
            extra.put("returnStrategy", result.returnStrategy());
        }
        if (result.backParallelPolicy() != null) {
            extra.put("backParallelPolicy", result.backParallelPolicy());
        }
        return extra;
    }

}
