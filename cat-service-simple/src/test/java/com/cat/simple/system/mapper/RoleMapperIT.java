package com.cat.simple.system.mapper;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.cat.simple.support.CatMapperIT;
import com.cat.simple.system.model.dto.RoleQueryDTO;
import com.cat.simple.system.model.entity.ApiPathDO;
import com.cat.simple.system.model.entity.PermissionDO;
import com.cat.simple.system.model.entity.RoleDO;
import com.cat.simple.system.model.vo.RoleVO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * RoleMapper L2 XML 联调测试（自动回滚，零脏数据）
 */
@CatMapperIT
@DisplayName("RoleMapper XML 联调测试")
class RoleMapperIT {

    @Autowired
    private RoleMapper roleMapper;
    @Autowired
    private ApiPathMapper apiPathMapper;
    @Autowired
    private PermissionMapper permissionMapper;

    @Test
    @DisplayName("角色分页查询 XML（含关键字筛选）应正常执行")
    void selectRolePageShouldExecuteCleanly() {
        RoleQueryDTO query = new RoleQueryDTO();
        query.setSearch("管理");

        IPage<RoleVO> page = roleMapper.selectRolePage(new Page<>(1, 5), query);

        assertThat(page).isNotNull();
        assertThat(page.getRecords()).isNotNull();
    }

    @Test
    @DisplayName("角色-API 与角色-权限关联增查删 XML 应正常执行并自动回滚")
    void roleRelationXmlStatementsShouldWorkAndRollback() {
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        RoleDO role = new RoleDO();
        role.setName("it_role_" + suffix);
        role.setAdmin("0");
        roleMapper.insert(role);

        ApiPathDO api = new ApiPathDO();
        api.setServer("it-server-" + suffix);
        api.setPath("/it/path/" + suffix);
        api.setWhiteList("0");
        api.setName("IT接口");
        api.setGroupName("IT分组");
        apiPathMapper.insert(api);

        PermissionDO perm = new PermissionDO();
        perm.setParentId(0);
        perm.setScope("ADMIN");
        perm.setType("MENU");
        perm.setName("IT权限");
        perm.setPath("/console/it/" + suffix);
        perm.setSort(0);
        perm.setAccessMode("ROLE");
        perm.setStatus("1");
        permissionMapper.insert(perm);

        LocalDateTime now = LocalDateTime.now();
        roleMapper.insertRoleApiRelation(role.getId(),
                List.of(Map.of("server", api.getServer(), "apiPath", api.getPath())), now);
        roleMapper.insertRolePermissionRelation(role.getId(), List.of(perm.getId()), now);

        assertThat(roleMapper.countApiByRoleId(role.getId())).isEqualTo(1L);
        assertThat(roleMapper.countActiveUsersByRoleId(role.getId())).isEqualTo(0L);
        assertThat(roleMapper.selectRoleIdsByDirectApiPath(api.getServer(), api.getPath())).contains(role.getId());
        assertThat(roleMapper.selectRoleIdsByPermissionIds(List.of(perm.getId()))).contains(role.getId());

        assertThat(roleMapper.deleteRoleApiRelation(role.getId())).isEqualTo(1);
        assertThat(roleMapper.deleteRolePermissionRelation(role.getId())).isEqualTo(1);
        assertThat(roleMapper.deleteUserRoleByRoleId(role.getId())).isGreaterThanOrEqualTo(0);
    }

}
