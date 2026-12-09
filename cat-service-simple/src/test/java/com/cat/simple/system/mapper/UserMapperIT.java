package com.cat.simple.system.mapper;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.cat.simple.support.CatMapperIT;
import com.cat.simple.system.constant.OrgConstants;
import com.cat.simple.system.constant.UserConstants;
import com.cat.simple.system.model.dto.UserQueryDTO;
import com.cat.simple.system.model.entity.RoleDO;
import com.cat.simple.system.model.entity.UserDO;
import com.cat.simple.system.model.vo.UserVO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 用户模块 Mapper 层完整联调测试样板（L2）：
 * 覆盖 {@code UserMapper.xml} 全部手写 SQL、分页插件与字段自动填充；
 * 由 {@link CatMapperIT} 统一提供事务自动回滚，不留脏数据。
 */
@CatMapperIT
@DisplayName("UserMapper XML 联调测试")
class UserMapperIT {

    @Autowired
    private UserMapper userMapper;

    @Autowired
    private RoleMapper roleMapper;

    @Test
    @DisplayName("分页查询 XML 应正常执行并返回合法分页结果")
    void selectUserPageShouldExecuteXmlQueryWithPagination() {
        // given
        UserQueryDTO query = new UserQueryDTO();

        // when
        IPage<UserVO> page = userMapper.selectUserPage(new Page<>(1, 5), query);

        // then
        assertThat(page).isNotNull();
        assertThat(page.getRecords()).isNotNull();
        assertThat(page.getSize()).isEqualTo(5L);
        assertThat(page.getTotal()).isGreaterThanOrEqualTo(page.getRecords().size());
    }

    @Test
    @DisplayName("分页查询携带 search / roleId / orgId 动态条件时，XML 关联与筛选语句不应报 SQL 语法错")
    void selectUserPageShouldSupportAllDynamicFilterBranches() {
        // given: 覆盖 UserMapper.xml 中全部 <if> 动态 JOIN 与 WHERE 分支
        UserQueryDTO query = new UserQueryDTO();
        query.setSearch("admin");
        query.setRoleId(1);
        query.setOrgId(-1);

        // when
        IPage<UserVO> page = userMapper.selectUserPage(new Page<>(1, 5), query);

        // then
        assertThat(page).isNotNull();
        assertThat(page.getRecords()).isNotNull();
    }

    @Test
    @DisplayName("写入用户应触发 MetaObjectHandler 自动填充，并在测试结束后自动回滚")
    void insertShouldAutoFillFieldsAndRollbackAutomatically() {
        // given
        UserDO user = insertTempUser();

        // when
        UserDO loaded = userMapper.selectById(user.getId());

        // then
        assertThat(loaded).isNotNull();
        assertThat(loaded.getUsername()).isEqualTo(user.getUsername());
        assertThat(loaded.getDeleted()).isEqualTo("0");
        assertThat(loaded.getCreateTime()).isNotNull();
        assertThat(loaded.getUpdateTime()).isNotNull();
    }

    @Test
    @DisplayName("用户-角色关联 XML（新增、单条解绑、按用户清空）应正常执行并自动回滚")
    void userRoleXmlStatementsShouldInsertAndDeleteCleanly() {
        // given: 同事务内插入临时用户与临时角色，不依赖已有种子数据
        UserDO tempUser = insertTempUser();
        RoleDO tempRole = new RoleDO();
        tempRole.setName("it_role_" + shortUuid());
        tempRole.setAdmin("0");
        roleMapper.insert(tempRole);

        // when & then: 绑定 -> 单条移除 -> 再绑定 -> 按用户全量清空
        int inserted = userMapper.insertUserAndRole(tempUser.getId(), tempRole.getId(), LocalDateTime.now());
        assertThat(inserted).isEqualTo(1);

        int removedSingle = userMapper.removeUserAndRole(tempUser.getId(), tempRole.getId());
        assertThat(removedSingle).isEqualTo(1);

        userMapper.insertUserAndRole(tempUser.getId(), tempRole.getId(), LocalDateTime.now());
        int deletedAll = userMapper.deleteRolesByUserId(tempUser.getId());
        assertThat(deletedAll).isEqualTo(1);
    }

    @Test
    @DisplayName("用户-机构关联 XML（新增根机构、单条解绑、按用户清空）应正常执行并自动回滚")
    void userOrgXmlStatementsShouldInsertAndDeleteCleanly() {
        // given: 使用临时用户与虚拟根机构(-1)，不依赖已有机构记录
        UserDO tempUser = insertTempUser();

        // when & then: 绑定 -> 单条移除 -> 再绑定 -> 按用户全量清空
        int inserted = userMapper.insertUserAndOrg(tempUser.getId(), OrgConstants.ROOT_PARENT_ID, LocalDateTime.now());
        assertThat(inserted).isEqualTo(1);

        int removedSingle = userMapper.removeUserAndOrg(tempUser.getId(), OrgConstants.ROOT_PARENT_ID);
        assertThat(removedSingle).isEqualTo(1);

        userMapper.insertUserAndOrg(tempUser.getId(), OrgConstants.ROOT_PARENT_ID, LocalDateTime.now());
        int deletedAll = userMapper.deleteOrgsByUserId(tempUser.getId());
        assertThat(deletedAll).isEqualTo(1);
    }

    private UserDO insertTempUser() {
        UserDO user = new UserDO();
        user.setType(UserConstants.USER_TYPE_NORMAL);
        user.setUsername("it_" + shortUuid());
        user.setNickname("集成测试临时用户");
        user.setPassword("placeholder-hash");
        int affected = userMapper.insert(user);
        assertThat(affected).isEqualTo(1);
        assertThat(user.getId()).isNotNull();
        return user;
    }

    private static String shortUuid() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 8);
    }

}
