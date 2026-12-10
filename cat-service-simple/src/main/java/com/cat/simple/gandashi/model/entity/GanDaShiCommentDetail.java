package com.cat.simple.gandashi.model.entity;

import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.experimental.Accessors;

import java.io.Serial;

/**
 * 干大事帖子评论联表查询聚合结果（附带评论人昵称与被回复人昵称）
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Accessors(chain = true)
public class GanDaShiCommentDetail extends GanDaShiCommentDO {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 评论人昵称
     */
    private String createByName;

    /**
     * 被回复评论人昵称（仅二级回复且回复对象不是一级主评时非空）
     */
    private String replayName;

}
