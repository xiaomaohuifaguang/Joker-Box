package com.cat.simple.gandashi.model.entity;

import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.experimental.Accessors;

import java.io.Serial;

/**
 * 干大事主贴联表查询聚合结果（附带创建人用户名与昵称）
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Accessors(chain = true)
public class GanDaShiPostDetail extends GanDaShiPostDO {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 创建人用户名
     */
    private String createUsername;

    /**
     * 创建人昵称
     */
    private String createByName;

}
