package com.cat.simple.website.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.cat.simple.website.model.dto.WebsiteQueryDTO;
import com.cat.simple.website.model.entity.WebsiteDO;
import org.apache.ibatis.annotations.Param;

/**
 * 网站收藏表 Mapper
 */
public interface WebsiteMapper extends BaseMapper<WebsiteDO> {

    /**
     * 条件分页查询网站收藏列表
     */
    IPage<WebsiteDO> selectWebsitePage(Page<WebsiteDO> page, @Param("param") WebsiteQueryDTO param);

}
