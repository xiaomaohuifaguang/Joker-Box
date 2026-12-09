package com.cat.common.mybatis.handler;

import com.baomidou.mybatisplus.core.handlers.MetaObjectHandler;
import org.apache.ibatis.reflection.MetaObject;

import java.time.LocalDateTime;

/**
 * MyBatis-Plus 公共字段自动填充处理器（createTime / updateTime / deleted）
 */
public class CatMetaObjectHandler implements MetaObjectHandler {

    @Override
    public void insertFill(MetaObject metaObject) {
        LocalDateTime now = LocalDateTime.now();
        strictInsertFill(metaObject, "createTime", () -> now, LocalDateTime.class);
        strictInsertFill(metaObject, "updateTime", () -> now, LocalDateTime.class);
        strictInsertFill(metaObject, "deleted", () -> "0", String.class);
    }

    @Override
    public void updateFill(MetaObject metaObject) {
        // 实体通过 selectById 查出后再更新时 updateTime 已有旧值，strictUpdateFill 不会覆盖，需主动刷新
        if (metaObject.hasSetter("updateTime")
                && LocalDateTime.class.equals(metaObject.getSetterType("updateTime"))) {
            setFieldValByName("updateTime", LocalDateTime.now(), metaObject);
        }
    }

}
