package com.cat.simple.system.mapper;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.cat.simple.support.CatMapperIT;
import com.cat.simple.system.model.dto.ApiPathQueryDTO;
import com.cat.simple.system.model.entity.ApiPathDO;
import com.cat.simple.system.model.vo.ApiPathVO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * ApiPathMapper L2 XML 联调测试（自动回滚，零脏数据）
 */
@CatMapperIT
@DisplayName("ApiPathMapper XML 联调测试")
class ApiPathMapperIT {

    @Autowired
    private ApiPathMapper apiPathMapper;

    @Test
    @DisplayName("API 路径分页、服务分组选择器、按角色/菜单查询与失效关联清理 XML 应正常执行")
    void apiPathXmlStatementsShouldExecuteCleanly() {
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        String server = "it-srv-" + suffix;
        String group = "IT分组_" + suffix;
        String path = "/it/api/" + suffix;

        ApiPathDO entity = new ApiPathDO();
        entity.setServer(server);
        entity.setGroupName(group);
        entity.setPath(path);
        entity.setName("IT接口");
        entity.setWhiteList("0");
        apiPathMapper.insert(entity);

        ApiPathQueryDTO query = new ApiPathQueryDTO();
        query.setServer(server);
        query.setGroupName(group);
        query.setSearch(suffix);

        IPage<ApiPathVO> page = apiPathMapper.selectApiPathPage(new Page<>(1, 5), query);
        assertThat(page.getTotal()).isEqualTo(1L);

        assertThat(apiPathMapper.selectServers()).contains(server);
        assertThat(apiPathMapper.selectGroups(server)).containsExactly(group);
        assertThat(apiPathMapper.selectListByRoleId(null, server, group)).hasSize(1);
        assertThat(apiPathMapper.selectListByPermissionId(-999, server, group)).hasSize(1);
        assertThat(apiPathMapper.selectAllByRoleId(-999)).isEmpty();
        assertThat(apiPathMapper.deleteStaleRoleApi(server, List.of(path))).isGreaterThanOrEqualTo(0);
        assertThat(apiPathMapper.deleteStalePermissionApi(server, List.of(path))).isGreaterThanOrEqualTo(0);
    }

}
