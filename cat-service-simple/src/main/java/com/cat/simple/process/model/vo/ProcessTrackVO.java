package com.cat.simple.process.model.vo;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.experimental.Accessors;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;

/**
 * 流程运行轨迹视图
 */
@Data
@Accessors(chain = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
@Schema(description = "流程运行轨迹")
public class ProcessTrackVO {

    @Schema(description = "已走过的节点 ID 列表（去重有序）")
    private List<String> doneNodeIds = new ArrayList<>();

    @Schema(description = "已走过的连线 ID 列表（BPMN sequenceFlow id，去重有序）")
    private List<String> passedEdgeIds = new ArrayList<>();

    @Schema(description = "当前活动节点 ID 列表（去重有序）")
    private List<String> activeNodeIds = new ArrayList<>();

    @Schema(description = "当前任务所在节点 ID")
    private String currentNodeId;

    @Schema(description = "流程处理记录时间线")
    private List<ProcessHandleInfoVO> processHandleInfoList;

    @Schema(description = "按节点与轮次分组的处理记录")
    private Map<String, List<RoundRecordVO>> nodeRoundRecordInfoList;

    /**
     * 填充处理记录并自动按节点 ID 与轮次（升序）分组（跳过无节点 Key 的记录避免 NPE）
     */
    public ProcessTrackVO setProcessHandleInfoList(List<ProcessHandleInfoVO> list) {
        this.processHandleInfoList = list;
        this.nodeRoundRecordInfoList = new LinkedHashMap<>();
        if (CollectionUtils.isEmpty(list)) {
            return this;
        }
        Map<String, List<ProcessHandleInfoVO>> byNode = list.stream()
                .filter(item -> item != null && StringUtils.hasText(item.getTaskDefinitionKey()))
                .collect(Collectors.groupingBy(
                        ProcessHandleInfoVO::getTaskDefinitionKey,
                        LinkedHashMap::new,
                        Collectors.toList()
                ));
        byNode.forEach((nodeId, nodeRecords) -> {
            Map<Integer, List<ProcessHandleInfoVO>> byRound = nodeRecords.stream()
                    .collect(Collectors.groupingBy(
                            r -> r.getRound() == null ? 1 : r.getRound(),
                            TreeMap::new,
                            Collectors.toList()
                    ));
            List<RoundRecordVO> rounds = byRound.entrySet().stream()
                    .map(e -> new RoundRecordVO(e.getKey(), e.getValue()))
                    .toList();
            this.nodeRoundRecordInfoList.put(nodeId, rounds);
        });
        return this;
    }

}
