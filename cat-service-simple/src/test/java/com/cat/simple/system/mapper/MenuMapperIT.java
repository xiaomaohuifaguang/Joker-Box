package com.cat.simple.system.mapper;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.cat.simple.support.CatMapperIT;
import com.cat.simple.system.constant.MenuConstants;
import com.cat.simple.system.model.dto.MenuQueryDTO;
import com.cat.simple.system.model.entity.ApiPathDO;
import com.cat.simple.system.model.entity.MenuDO;
import com.cat.simple.system.model.vo.MenuVO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * MenuMapper L2 XML 联调测试（自动回滚，零脏数据）
 */
@CatMapperIT
@DisplayName("MenuMapper XML 联调测试")
class MenuMapperIT {

    @Autowired
    private MenuMapper menuMapper;
    @Autowired
    private ApiPathMapper apiPathMapper;

    @Test
    @DisplayName("菜单分页与按权限查询 XML（超管/角色/匿名分支）应正常执行")
    void selectMenuPageAndQueryAllByAuthShouldExecuteCleanly() {
        MenuQueryDTO query = new MenuQueryDTO();
        query.setSearch("系统");
        query.setMenuType(MenuConstants.MENU_TYPE_ADMIN);

        IPage<MenuVO> page = menuMapper.selectMenuPage(new Page<>(1, 5), query);
        assertThat(page).isNotNull();
        assertThat(page.getRecords()).isNotNull();

        assertThat(menuMapper.queryAllByAuth(null, true)).isNotNull();
        assertThat(menuMapper.queryAllByAuth(List.of(2), false)).isNotNull();
        assertThat(menuMapper.queryAllByAuth(null, false)).isNotNull();
    }

    @Test
    @DisplayName("菜单-API 关联增删与按菜单删角色关联 XML 应正常执行并自动回滚")
    void menuRelationXmlStatementsShouldWorkAndRollback() {
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        MenuDO menu = new MenuDO();
        menu.setParentId(-1);
        menu.setPath("/it/menu/" + suffix);
        menu.setName("IT菜单_" + suffix);
        menu.setMenuType(-1);
        menu.setWhiteList("0");
        menuMapper.insert(menu);

        ApiPathDO api = new ApiPathDO();
        api.setServer("it-server-" + suffix);
        api.setPath("/it/menuApi/" + suffix);
        api.setWhiteList("0");
        api.setName("IT菜单API");
        api.setGroupName("IT分组");
        apiPathMapper.insert(api);

        int inserted = menuMapper.insertMenuApiRelation(menu.getId(),
                List.of(Map.of("server", api.getServer(), "apiPath", api.getPath())),
                LocalDateTime.now());
        assertThat(inserted).isEqualTo(1);
        assertThat(menuMapper.deleteMenuApiRelation(menu.getId())).isEqualTo(1);
        assertThat(menuMapper.deleteRoleMenuByMenuId(menu.getId())).isGreaterThanOrEqualTo(0);
    }

}
