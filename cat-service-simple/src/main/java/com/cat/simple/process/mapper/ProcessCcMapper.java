package com.cat.simple.process.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.cat.simple.process.model.dto.ProcessCcQueryDTO;
import com.cat.simple.process.model.entity.ProcessCcDO;
import com.cat.simple.process.model.entity.ProcessCcRow;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 流程抄送收件箱表 Mapper（对应 {@code cat_process_cc}）
 */
public interface ProcessCcMapper extends BaseMapper<ProcessCcDO> {

    /**
     * 批量 Upsert 抄送记录（每人每流程实例唯一，再次抄送原地刷新最新摘要、累加次数并重置未读）
     */
    int batchUpsert(@Param("list") List<ProcessCcDO> list);

    /**
     * 审批中心·抄送我的分页查询（默认按最近抄送时间倒序）
     */
    IPage<ProcessCcRow> selectCcPage(IPage<?> page,
                                     @Param("param") ProcessCcQueryDTO param,
                                     @Param("userId") String userId);

    /**
     * 统计当前用户在指定分类下的未读抄送数量
     */
    long countUnreadCc(@Param("processCategory") String processCategory,
                       @Param("userId") String userId);

    /**
     * 标记当前用户指定流程实例的抄送记录为已读（幂等）
     */
    int markRead(@Param("instanceId") Integer instanceId,
                 @Param("userId") String userId,
                 @Param("readTime") LocalDateTime readTime);

    /**
     * 按流程分类一键将当前用户的全部未读抄送标记为已读
     */
    int markAllRead(@Param("processCategory") String processCategory,
                    @Param("userId") String userId,
                    @Param("readTime") LocalDateTime readTime);

    /**
     * 判断当前用户是否为该流程实例的被抄送人（命中唯一索引点查）
     */
    boolean existsByInstanceAndUser(@Param("instanceId") Integer instanceId,
                                    @Param("userId") String userId);

}
