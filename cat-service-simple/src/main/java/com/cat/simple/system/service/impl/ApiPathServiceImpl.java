package com.cat.simple.system.service.impl;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.cat.common.cache.CacheService;
import com.cat.common.exception.BaseBusinessException;
import com.cat.common.model.Cascade;
import com.cat.common.model.SelectOption;
import com.cat.common.model.page.PageResult;
import com.cat.common.mybatis.util.PageUtils;
import com.cat.common.mybatis.util.TransactionUtils;
import com.cat.simple.system.constant.RoleConstants;
import com.cat.simple.system.mapper.ApiPathMapper;
import com.cat.simple.system.model.convert.ApiPathConvert;
import com.cat.simple.system.model.dto.ApiPathQueryDTO;
import com.cat.simple.system.model.dto.ApiPathSaveDTO;
import com.cat.simple.system.model.dto.ApiPathUpdateDTO;
import com.cat.simple.system.model.entity.ApiPathDO;
import com.cat.simple.system.model.vo.ApiPathVO;
import com.cat.simple.system.service.ApiPathService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * API 路径管理服务实现
 */
@Service
@RequiredArgsConstructor
public class ApiPathServiceImpl implements ApiPathService {

    private final ApiPathMapper apiPathMapper;
    private final CacheService cacheService;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void saveBatch(String server, List<ApiPathSaveDTO> apiPaths) {
        if (!StringUtils.hasText(server)) {
            throw new BaseBusinessException("服务名称不能为空");
        }
        String trimmedServer = server.trim();
        if (CollectionUtils.isEmpty(apiPaths)) {
            return;
        }

        List<String> retainedPaths = new ArrayList<>(apiPaths.size());
        for (ApiPathSaveDTO dto : apiPaths) {
            retainedPaths.add(dto.getPath());
            upsertSingle(trimmedServer, dto);
        }

        apiPathMapper.deleteStaleRoleApi(trimmedServer, retainedPaths);
        apiPathMapper.deleteStaleMenuApi(trimmedServer, retainedPaths);
        apiPathMapper.delete(Wrappers.<ApiPathDO>lambdaQuery()
                .eq(ApiPathDO::getServer, trimmedServer)
                .notIn(ApiPathDO::getPath, retainedPaths));
        TransactionUtils.afterCommit(() -> cacheService.delete(RoleConstants.API_PATH_AUTH));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void update(ApiPathUpdateDTO dto) {
        ApiPathDO existing = apiPathMapper.selectOne(Wrappers.<ApiPathDO>lambdaQuery()
                .eq(ApiPathDO::getServer, dto.getServer())
                .eq(ApiPathDO::getPath, dto.getPath()));
        if (existing == null) {
            throw new BaseBusinessException("API路径不存在");
        }
        apiPathMapper.update(null, Wrappers.<ApiPathDO>lambdaUpdate()
                .set(ApiPathDO::getWhiteList, dto.getWhiteList())
                .set(ApiPathDO::getUpdateTime, LocalDateTime.now())
                .eq(ApiPathDO::getServer, dto.getServer())
                .eq(ApiPathDO::getPath, dto.getPath()));
        String field = dto.getServer() + ":" + dto.getPath();
        TransactionUtils.afterCommit(() -> cacheService.hDelete(RoleConstants.API_PATH_AUTH.prefix(), field));
    }

    @Override
    public PageResult<ApiPathVO> queryPage(ApiPathQueryDTO query) {
        ApiPathQueryDTO param = query == null ? new ApiPathQueryDTO() : query;
        IPage<ApiPathVO> mpPage = apiPathMapper.selectApiPathPage(PageUtils.toPage(param), param);
        return PageUtils.toPageResult(mpPage);
    }

    @Override
    public ApiPathVO info(String server, String path) {
        ApiPathDO entity = apiPathMapper.selectOne(Wrappers.<ApiPathDO>lambdaQuery()
                .eq(ApiPathDO::getServer, server)
                .eq(ApiPathDO::getPath, path));
        if (entity == null) {
            throw new BaseBusinessException("API路径不存在");
        }
        return ApiPathConvert.INSTANCE.toVO(entity);
    }

    @Override
    public List<SelectOption> selector(String server) {
        List<String> items = StringUtils.hasText(server)
                ? apiPathMapper.selectGroups(server)
                : apiPathMapper.selectServers();
        return items.stream()
                .map(item -> new SelectOption(item, item))
                .toList();
    }

    @Override
    public List<Cascade> cascadeServerGroup() {
        List<String> servers = apiPathMapper.selectServers();
        List<Cascade> result = new ArrayList<>(servers.size());
        for (String server : servers) {
            List<Cascade> children = apiPathMapper.selectGroups(server).stream()
                    .map(group -> new Cascade().setValue(group).setLabel(group))
                    .toList();
            result.add(new Cascade()
                    .setValue(server)
                    .setLabel(server)
                    .setChildren(children));
        }
        return result;
    }

    private void upsertSingle(String server, ApiPathSaveDTO dto) {
        ApiPathDO existing = apiPathMapper.selectOne(Wrappers.<ApiPathDO>lambdaQuery()
                .eq(ApiPathDO::getServer, server)
                .eq(ApiPathDO::getPath, dto.getPath()));

        if (existing == null) {
            ApiPathDO entity = ApiPathConvert.INSTANCE.toDO(dto);
            entity.setServer(server);
            entity.setWhiteList("1".equals(dto.getWhiteList()) ? "1" : "0");
            apiPathMapper.insert(entity);
        } else {
            String targetWhiteList = "1".equals(dto.getWhiteList()) ? "1" : existing.getWhiteList();
            apiPathMapper.update(null, Wrappers.<ApiPathDO>lambdaUpdate()
                    .set(ApiPathDO::getName, dto.getName())
                    .set(ApiPathDO::getGroupName, dto.getGroupName())
                    .set(ApiPathDO::getWhiteList, targetWhiteList)
                    .set(ApiPathDO::getUpdateTime, LocalDateTime.now())
                    .eq(ApiPathDO::getServer, server)
                    .eq(ApiPathDO::getPath, dto.getPath()));
        }
    }

}
