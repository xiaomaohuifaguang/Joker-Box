package com.cat.simple.system.mapper;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.cat.simple.support.CatMapperIT;
import com.cat.simple.system.constant.OrgConstants;
import com.cat.simple.system.model.dto.OrgQueryDTO;
import com.cat.simple.system.model.entity.OrgDO;
import com.cat.simple.system.model.vo.OrgVO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * OrgMapper L2 XML 联调测试（自动回滚，零脏数据）
 */
@CatMapperIT
@DisplayName("OrgMapper XML 联调测试")
class OrgMapperIT {

    @Autowired
    private OrgMapper orgMapper;

    @Test
    @DisplayName("机构分页、用户关联机构查询与活跃用户统计 XML 应正常执行")
    void orgXmlQueriesShouldExecuteCleanly() {
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        OrgDO tempOrg = new OrgDO();
        tempOrg.setParentId(OrgConstants.ROOT_PARENT_ID);
        tempOrg.setName("IT机构_" + suffix);
        orgMapper.insert(tempOrg);

        OrgQueryDTO query = new OrgQueryDTO();
        query.setParentId(OrgConstants.ROOT_PARENT_ID);
        query.setSearch("IT机构_" + suffix);

        IPage<OrgVO> page = orgMapper.selectOrgPage(new Page<>(1, 5), query);
        assertThat(page.getTotal()).isEqualTo(1L);
        assertThat(page.getRecords()).extracting(OrgVO::getId).containsExactly(tempOrg.getId());

        assertThat(orgMapper.countActiveUsersByOrgId(tempOrg.getId())).isEqualTo(0L);
        assertThat(orgMapper.getOrgsByUserId(-999)).isEmpty();
        assertThat(orgMapper.getOrgIdsByUserId(-999)).isEmpty();
    }

}
