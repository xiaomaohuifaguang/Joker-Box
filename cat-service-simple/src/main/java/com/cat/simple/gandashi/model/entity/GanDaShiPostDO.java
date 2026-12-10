package com.cat.simple.gandashi.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.experimental.Accessors;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 干大事主贴持久化对象（映射表 {@code cat_gan_da_shi_post}）
 */
@Data
@Accessors(chain = true)
@TableName("cat_gan_da_shi_post")
public class GanDaShiPostDO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    private Integer id;

    private String title;

    private String content;

    private String text;

    private String digest;

    @TableLogic
    private String deleted;

    private String createBy;

    private LocalDateTime createTime;

    private Integer viewCount;

}
