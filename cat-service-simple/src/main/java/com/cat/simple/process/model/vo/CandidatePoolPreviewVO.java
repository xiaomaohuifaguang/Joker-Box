package com.cat.simple.process.model.vo;

import com.cat.simple.system.model.vo.UserSelectorVO;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.experimental.Accessors;

import java.util.List;

/**
 * 画布选人策略组实时预览结果视图
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Accessors(chain = true)
@Schema(description = "选人策略组实时预览结果")
public class CandidatePoolPreviewVO {

    @Schema(description = "排除后最终命中的活跃用户总人数")
    private int total;

    @Schema(description = "各策略组各自交集命中人数数组（与入参 groups 下标一一对应）")
    private List<Integer> groupCounts;

    @Schema(description = "排除条件实际从主体并集中过滤掉的人数")
    private int excludedCount;

    @Schema(description = "人员列表是否因超过预览上限(50人)而被截断")
    private boolean truncated;

    @Schema(description = "按最终顺序返回的前 50 名命中用户明细")
    private List<UserSelectorVO> users;

}
