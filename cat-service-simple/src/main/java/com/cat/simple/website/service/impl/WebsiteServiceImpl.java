package com.cat.simple.website.service.impl;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.cat.common.exception.BaseBusinessException;
import com.cat.common.model.page.PageResult;
import com.cat.common.mybatis.util.PageUtils;
import com.cat.simple.website.mapper.WebsiteMapper;
import com.cat.simple.website.model.convert.WebsiteConvert;
import com.cat.simple.website.model.dto.WebsiteCreateDTO;
import com.cat.simple.website.model.dto.WebsiteQueryDTO;
import com.cat.simple.website.model.dto.WebsiteUpdateDTO;
import com.cat.simple.website.model.entity.WebsiteDO;
import com.cat.simple.website.model.vo.WebsiteGroupVO;
import com.cat.simple.website.model.vo.WebsiteVO;
import com.cat.simple.website.service.WebsiteService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 网站收藏管理服务实现
 */
@Service
@RequiredArgsConstructor
public class WebsiteServiceImpl implements WebsiteService {

    private static final String DEFAULT_GROUP_NAME = "默认";

    private final WebsiteMapper websiteMapper;

    @Override
    public PageResult<WebsiteVO> queryPage(WebsiteQueryDTO query) {
        WebsiteQueryDTO param = query == null ? new WebsiteQueryDTO() : query;
        IPage<WebsiteDO> mpPage = websiteMapper.selectWebsitePage(PageUtils.toPage(param), param);
        List<WebsiteVO> records = WebsiteConvert.INSTANCE.toVOList(mpPage.getRecords());
        return PageResult.of(records, mpPage.getTotal(), mpPage.getCurrent(), mpPage.getSize());
    }

    @Override
    public List<WebsiteGroupVO> groups() {
        List<WebsiteDO> list = websiteMapper.selectList(
                Wrappers.<WebsiteDO>lambdaQuery().orderByAsc(WebsiteDO::getId));
        Map<String, List<WebsiteVO>> grouped = new LinkedHashMap<>();
        for (WebsiteDO entity : list) {
            String groupName = normalizeGroupName(entity.getGroupName());
            WebsiteVO vo = WebsiteConvert.INSTANCE.toVO(entity);
            vo.setGroupName(groupName);
            grouped.computeIfAbsent(groupName, key -> new ArrayList<>()).add(vo);
        }
        List<WebsiteGroupVO> result = new ArrayList<>(grouped.size());
        for (Map.Entry<String, List<WebsiteVO>> entry : grouped.entrySet()) {
            result.add(new WebsiteGroupVO(entry.getKey(), entry.getValue()));
        }
        return result;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Integer add(WebsiteCreateDTO dto) {
        LocalDateTime now = LocalDateTime.now();
        WebsiteDO entity = WebsiteConvert.INSTANCE.toDO(dto);
        entity.setTitle(dto.getTitle().trim());
        entity.setUrl(dto.getUrl().trim());
        entity.setGroupName(normalizeGroupName(dto.getGroupName()));
        entity.setCreateTime(now);
        entity.setUpdateTime(now);
        websiteMapper.insert(entity);
        return entity.getId();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void update(WebsiteUpdateDTO dto) {
        WebsiteDO existing = websiteMapper.selectById(dto.getId());
        if (existing == null) {
            throw new BaseBusinessException("网站收藏不存在: " + dto.getId());
        }
        existing.setTitle(dto.getTitle().trim())
                .setUrl(dto.getUrl().trim())
                .setGroupName(normalizeGroupName(dto.getGroupName()))
                .setDescription(dto.getDescription())
                .setUpdateTime(LocalDateTime.now());
        websiteMapper.updateById(existing);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void delete(Integer id) {
        if (websiteMapper.deleteById(id) == 0) {
            throw new BaseBusinessException("网站收藏不存在: " + id);
        }
    }

    @Override
    public WebsiteVO info(Integer id) {
        WebsiteDO entity = websiteMapper.selectById(id);
        if (entity == null) {
            throw new BaseBusinessException("网站收藏不存在: " + id);
        }
        return WebsiteConvert.INSTANCE.toVO(entity);
    }

    private String normalizeGroupName(String groupName) {
        return StringUtils.hasText(groupName) ? groupName.trim() : DEFAULT_GROUP_NAME;
    }

}
