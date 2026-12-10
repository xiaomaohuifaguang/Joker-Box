package com.cat.simple.stat.model.entity;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serial;
import java.io.Serializable;

/**
 * 统计中心只读聚合查询投影模型（非数据库表实体，用于替代裸 {@code HashMap<String, Object>}）
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class StatBucket implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 分组维度标签（如日期 {@code yyyy-MM-dd} 或接口名称）
     */
    private String label;

    /**
     * 聚合计数
     */
    private long count;

}
