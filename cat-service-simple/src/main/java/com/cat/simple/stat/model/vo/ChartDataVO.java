package com.cat.simple.stat.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.experimental.Accessors;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * 通用图表坐标数据视图对象（{@code ydata} 采用原始 {@code long[]}，确保 JSON 始终序列化为数值数组）
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Accessors(chain = true)
@Schema(description = "图表数据视图对象")
public class ChartDataVO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "X 轴标签集合")
    private List<String> xdata;

    @Schema(description = "Y 轴数值集合")
    private long[] ydata;

}
