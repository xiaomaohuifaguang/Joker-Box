package com.cat.simple.system.service;

import com.cat.common.model.Cascade;
import com.cat.common.model.SelectOption;
import com.cat.common.model.page.PageResult;
import com.cat.simple.system.model.dto.ApiPathQueryDTO;
import com.cat.simple.system.model.dto.ApiPathSaveDTO;
import com.cat.simple.system.model.dto.ApiPathUpdateDTO;
import com.cat.simple.system.model.vo.ApiPathVO;

import java.util.List;

/**
 * API 路径管理服务接口
 */
public interface ApiPathService {

    /**
     * 按服务维度全量同步 API 路径（增量 upsert 保留已开启的白名单标识，自动清理失效路径及其角色/菜单关联，事务提交后清理鉴权缓存）
     */
    void saveBatch(String server, List<ApiPathSaveDTO> apiPaths);

    /**
     * 更新单条 API 路径的白名单状态（事务提交后删除鉴权 Hash 中对应 field）
     */
    void update(ApiPathUpdateDTO dto);

    /**
     * 分页查询 API 路径列表
     */
    PageResult<ApiPathVO> queryPage(ApiPathQueryDTO query);

    /**
     * 按服务名与路径查询 API 详情（不存在抛出业务异常）
     */
    ApiPathVO info(String server, String path);

    /**
     * 下拉选择器：不传 server 返回去重服务列表，传入 server 返回该服务下的去重分组列表
     */
    List<SelectOption> selector(String server);

    /**
     * 查询「服务 → 分组」二级级联选择器数据
     */
    List<Cascade> cascadeServerGroup();

}
