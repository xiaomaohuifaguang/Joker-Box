package com.cat.simple.process.mapper;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.cat.simple.process.model.dto.ProcessDefinitionQueryDTO;
import com.cat.simple.process.model.dto.ProcessInstanceQueryDTO;
import com.cat.simple.process.model.entity.ProcessDefinitionDO;
import com.cat.simple.process.model.entity.ProcessInstanceRow;
import com.cat.simple.support.CatMapperIT;
import com.cat.simple.system.mapper.UserMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertNotNull;

@CatMapperIT
@Tag("integration")
@DisplayName("Process Mapper SQL 联调测试")
class ProcessMapperIT {

    @Autowired
    private ProcessDefinitionMapper processDefinitionMapper;

    @Autowired
    private ProcessInstanceMapper processInstanceMapper;

    @Autowired
    private ProcessHandleInfoMapper processHandleInfoMapper;

    @Autowired
    private UserMapper userMapper;

    @Test
    @DisplayName("流程定义、多视角实例（含我已办）与系统用户角色/机构扩展查询 SQL 语法正确")
    void verifyProcessSqlMappings() {
        ProcessDefinitionQueryDTO defQuery = new ProcessDefinitionQueryDTO();
        IPage<ProcessDefinitionDO> defPage = processDefinitionMapper.selectDefinitionPage(new Page<>(1, 5), defQuery);
        assertNotNull(defPage);

        ProcessInstanceQueryDTO instQuery = new ProcessInstanceQueryDTO();
        for (String type : List.of("0", "1", "2", "3", "4", "5", "6", "-1")) {
            IPage<ProcessInstanceRow> page = processInstanceMapper.selectInstancePage(new Page<>(1, 5), instQuery, type, "1");
            assertNotNull(page);
        }

        assertNotNull(processHandleInfoMapper.selectByProcessInstanceId(-1));
        assertNotNull(userMapper.selectUsersByRoleIds(List.of(1)));
        assertNotNull(userMapper.selectUsersByOrgIds(List.of(-1)));
    }

}
