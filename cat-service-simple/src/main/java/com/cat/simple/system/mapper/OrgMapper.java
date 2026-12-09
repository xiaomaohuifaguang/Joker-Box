package com.cat.simple.system.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.cat.simple.system.model.dto.OrgQueryDTO;
import com.cat.simple.system.model.entity.OrgDO;
import com.cat.simple.system.model.vo.OrgVO;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 组织机构表 Mapper 接口
 */
public interface OrgMapper extends BaseMapper<OrgDO> {

    IPage<OrgVO> selectOrgPage(IPage<?> page, @Param("query") OrgQueryDTO query);

    List<OrgDO> getOrgsByUserId(@Param("userId") Integer userId);

    List<Integer> getOrgIdsByUserId(@Param("userId") Integer userId);

    long countActiveUsersByOrgId(@Param("orgId") Integer orgId);

}
