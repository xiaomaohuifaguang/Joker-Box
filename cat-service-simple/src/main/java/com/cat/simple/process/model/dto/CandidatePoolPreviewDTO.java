package com.cat.simple.process.model.dto;

import com.cat.simple.process.engine.approval.CandidatePoolRule;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import lombok.experimental.Accessors;

import java.util.List;

/**
 * 画布选人策略组实时预览入参（严格与 {@link CandidatePoolRule} 同构）
 */
@Data
@Accessors(chain = true)
@Schema(description = "选人策略组实时预览入参")
public class CandidatePoolPreviewDTO {

    @NotNull(message = "策略组列表不能为空")
    @Schema(description = "策略组列表（组间取保序并集）", requiredMode = Schema.RequiredMode.REQUIRED)
    private List<RuleGroupDTO> groups;

    @Schema(description = "顶层平铺排除规则列表（可选，条目间并集后做人级集合差集）")
    private List<RuleItemDTO> excludes;

    @Data
    @Accessors(chain = true)
    @Schema(description = "策略组（组内规则条目取交集）")
    public static class RuleGroupDTO {

        @Schema(description = "组内规则条目列表（条目间取交集）", requiredMode = Schema.RequiredMode.REQUIRED)
        private List<RuleItemDTO> rules;
    }

    @Data
    @Accessors(chain = true)
    @Schema(description = "选人规则条目（单条内目标 ID 取并集）")
    public static class RuleItemDTO {

        @Schema(description = "规则维度类型（user / role / dept / group[预留]）",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "dept")
        private String type;

        @Schema(description = "目标正整数 ID 列表", requiredMode = Schema.RequiredMode.REQUIRED)
        private List<Integer> ids;

        @Schema(description = "是否包含下级子孙部门（仅 type=dept 时生效，默认 false）")
        private Boolean includeSubDept;
    }

    public CandidatePoolRule toRule() {
        List<CandidatePoolRule.RuleGroup> ruleGroups = groups == null ? List.of()
                : groups.stream()
                        .map(g -> g == null ? null : new CandidatePoolRule.RuleGroup(toItems(g.getRules())))
                        .toList();
        return new CandidatePoolRule(ruleGroups, toItems(excludes));
    }

    private static List<CandidatePoolRule.RuleItem> toItems(List<RuleItemDTO> items) {
        if (items == null) {
            return List.of();
        }
        return items.stream()
                .map(i -> i == null ? null : new CandidatePoolRule.RuleItem(i.getType(), i.getIds(), i.getIncludeSubDept()))
                .toList();
    }

}
