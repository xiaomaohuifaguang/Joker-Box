package com.cat.simple.system.mapper;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.cat.simple.support.CatMapperIT;
import com.cat.simple.system.model.dto.PermissionQueryDTO;
import com.cat.simple.system.model.entity.ApiPathDO;
import com.cat.simple.system.model.entity.PermissionDO;
import com.cat.simple.system.model.vo.PermissionVO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * PermissionMapper L2 XML 联调测试（自动回滚，零脏数据）
 */
@CatMapperIT
@DisplayName("PermissionMapper XML 联调测试")
class PermissionMapperIT {

    @Autowired
    private PermissionMapper permissionMapper;
    @Autowired
    private ApiPathMapper apiPathMapper;

    @Test
    @DisplayName("权限分页查询与全量有序查询 XML 应正常执行")
    void selectPermissionPageAndAllOrderedShouldExecuteCleanly() {
        PermissionQueryDTO query = new PermissionQueryDTO();
        query.setScope("ADMIN");
        query.setType("MENU");
        query.setStatus("1");
        query.setAccessMode("ROLE");
        query.setSearch("系统");

        IPage<PermissionVO> page = permissionMapper.selectPermissionPage(new Page<>(1, 5), query);
        assertThat(page).isNotNull();
        assertThat(page.getRecords()).isNotNull();
        assertThat(permissionMapper.selectAllOrdered()).isNotNull();
    }

    @Test
    @DisplayName("权限-API 关联增查删与按节点删角色关联 XML 应正常执行并自动回滚")
    void permissionRelationXmlStatementsShouldWorkAndRollback() {
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        PermissionDO perm = new PermissionDO();
        perm.setParentId(0);
        perm.setScope("ADMIN");
        perm.setType("MENU");
        perm.setName("IT权限_" + suffix);
        perm.setPath("/console/it/" + suffix);
        perm.setSort(0);
        perm.setAccessMode("ROLE");
        perm.setStatus("1");
        permissionMapper.insert(perm);

        ApiPathDO api = new ApiPathDO();
        api.setServer("it-server-" + suffix);
        api.setPath("/it/permApi/" + suffix);
        api.setWhiteList("0");
        api.setName("IT权限API");
        api.setGroupName("IT分组");
        apiPathMapper.insert(api);

        int inserted = permissionMapper.insertPermissionApiRelation(perm.getId(),
                List.of(Map.of("server", api.getServer(), "apiPath", api.getPath())),
                LocalDateTime.now());
        assertThat(inserted).isEqualTo(1);
        assertThat(permissionMapper.selectPermissionIdsByApiPath(api.getServer(), api.getPath()))
                .containsExactly(perm.getId());
        assertThat(permissionMapper.deletePermissionApiByPermissionIds(List.of(perm.getId()))).isEqualTo(1);
        assertThat(permissionMapper.deleteRolePermissionByPermissionIds(List.of(perm.getId()))).isGreaterThanOrEqualTo(0);
        assertThat(permissionMapper.selectPermissionIdsByRoleId(-999)).isEmpty();
    }

}
