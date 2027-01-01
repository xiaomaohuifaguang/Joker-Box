package com.cat.simple.process.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.experimental.Accessors;

import java.time.LocalDateTime;

/**
 * 流程抄送收件箱实体（对应表 {@code cat_process_cc}，每人每实例唯一）
 */
@Data
@Accessors(chain = true)
@TableName("cat_process_cc")
public class ProcessCcDO {

    @TableId(type = IdType.AUTO)
    private Integer id;

    private Integer processInstanceId;

    private String ccUserId;

    private String lastNodeId;

    private String lastNodeName;

    private String lastSourceType;

    private String lastFromUserId;

    private String lastRemark;

    private Integer ccCount;

    private String readStatus;

    private LocalDateTime readTime;

    private LocalDateTime lastCcTime;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;

}
