package com.cat.simple.website.service;

import com.cat.common.model.page.PageResult;
import com.cat.simple.website.model.dto.WebsiteCreateDTO;
import com.cat.simple.website.model.dto.WebsiteQueryDTO;
import com.cat.simple.website.model.dto.WebsiteUpdateDTO;
import com.cat.simple.website.model.vo.WebsiteGroupVO;
import com.cat.simple.website.model.vo.WebsiteVO;

import java.util.List;

/**
 * 网站收藏管理服务接口
 */
public interface WebsiteService {

    /**
     * 条件分页查询网站收藏列表
     */
    PageResult<WebsiteVO> queryPage(WebsiteQueryDTO query);

    /**
     * 按分组聚合查询全部网站收藏（空白分组名归入“默认”）
     */
    List<WebsiteGroupVO> groups();

    /**
     * 新增网站收藏并返回主键 ID
     */
    Integer add(WebsiteCreateDTO dto);

    /**
     * 修改网站收藏
     */
    void update(WebsiteUpdateDTO dto);

    /**
     * 删除网站收藏
     */
    void delete(Integer id);

    /**
     * 查询网站收藏详情
     */
    WebsiteVO info(Integer id);

}
