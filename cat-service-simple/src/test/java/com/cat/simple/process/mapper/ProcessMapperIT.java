package com.cat.simple.process.mapper;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.cat.simple.process.model.dto.ProcessCcQueryDTO;
import com.cat.simple.process.model.dto.ProcessDefinitionQueryDTO;
import com.cat.simple.process.model.dto.ProcessQueryBaseDTO;
import com.cat.simple.process.model.entity.ProcessDefinitionDO;
import com.cat.simple.process.model.entity.ProcessInstanceRow;
import com.cat.simple.process.model.entity.ProcessTaskRow;
import com.cat.simple.support.CatMapperIT;
import com.cat.simple.system.mapper.UserMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDateTime;
import java.util.Arrays;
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
    private ProcessTaskMapper processTaskMapper;

    @Autowired
    private ProcessHandleInfoMapper processHandleInfoMapper;

    @Autowired
    private ProcessCcMapper processCcMapper;

    @Autowired
    private UserMapper userMapper;

    @Test
    @DisplayName("流程定义、流程实例/任务拆分查询及角标计数 SQL 语法正确")
    void verifyProcessSqlMappings() {
        ProcessDefinitionQueryDTO defQuery = new ProcessDefinitionQueryDTO();
        IPage<ProcessDefinitionDO> defPage = processDefinitionMapper.selectDefinitionPage(new Page<>(1, 5), defQuery);
        assertNotNull(defPage);

        ProcessQueryBaseDTO query = new ProcessQueryBaseDTO().setProcessCategory("default");
        for (String lockedStatus : Arrays.asList("0", "1", null)) {
            IPage<ProcessInstanceRow> startedPage = processInstanceMapper.selectMyStartedPage(
                    new Page<>(1, 5), query, lockedStatus, "1");
            assertNotNull(startedPage);
        }
        assertNotNull(processInstanceMapper.selectApprovalDonePage(new Page<>(1, 5), query, "1"));
        assertNotNull(processInstanceMapper.countMyStartedByStatus("default", "1"));

        IPage<ProcessTaskRow> applyTasks = processTaskMapper.selectApplyPendingTaskPage(new Page<>(1, 5), query, "1");
        assertNotNull(applyTasks);
        assertNotNull(processTaskMapper.selectApprovalTodoTaskPage(new Page<>(1, 5), query, "1"));
        assertNotNull(processTaskMapper.selectApprovalToClaimTaskPage(new Page<>(1, 5), query, "1"));
        assertNotNull(processTaskMapper.selectApprovalDelegatedTaskPage(new Page<>(1, 5), query, "1"));
        processTaskMapper.countApplyPendingTasks("default", "1");
        processTaskMapper.countApprovalTodoTasks("default", "1");
        processTaskMapper.countApprovalToClaimTasks("default", "1");
        processTaskMapper.countApprovalDelegatedTasks("default", "1");

        assertNotNull(processHandleInfoMapper.selectByProcessInstanceId(-1));
        ProcessCcQueryDTO ccQuery = new ProcessCcQueryDTO().setReadStatus("0");
        ccQuery.setProcessCategory("default");
        assertNotNull(processCcMapper.selectCcPage(new Page<>(1, 5), ccQuery, "1"));
        processCcMapper.countUnreadCc("default", "1");
        processCcMapper.existsByInstanceAndUser(-1, "1");
        processCcMapper.markRead(-1, "1", LocalDateTime.now());
        processCcMapper.markAllRead("default", "1", LocalDateTime.now());
        assertNotNull(userMapper.selectUsersByRoleIds(List.of(1)));
        assertNotNull(userMapper.selectUsersByOrgIds(List.of(-1)));
    }

}
