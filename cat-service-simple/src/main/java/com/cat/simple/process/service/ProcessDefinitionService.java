package com.cat.simple.process.service;

import com.cat.common.model.SelectOption;
import com.cat.common.model.page.PageResult;
import com.cat.simple.process.model.dto.CandidatePoolPreviewDTO;
import com.cat.simple.process.model.dto.ProcessDefinitionCreateDTO;
import com.cat.simple.process.model.dto.ProcessDefinitionQueryDTO;
import com.cat.simple.process.model.dto.ProcessDefinitionRollbackDTO;
import com.cat.simple.process.model.dto.ProcessDefinitionUpdateDTO;
import com.cat.simple.process.model.dto.ProcessDefinitionValidateDTO;
import com.cat.simple.process.model.vo.CandidatePoolPreviewVO;
import com.cat.simple.process.model.vo.ProcessDefinitionDetailVO;
import com.cat.simple.process.model.vo.ProcessDefinitionVO;
import com.cat.simple.process.model.vo.ProcessDefinitionVersionVO;
import com.cat.simple.process.model.vo.ProcessStartInfoVO;
import com.cat.simple.process.model.vo.ProcessValidationResultVO;
import com.cat.simple.system.model.vo.UserSelectorVO;

import java.util.List;

/**
 * 流程定义管理服务接口
 */
public interface ProcessDefinitionService {

    /**
     * 新增流程定义草稿（松规则校验，生成唯一 processKey 并保存 DRAFT 快照）
     */
    ProcessDefinitionDetailVO add(ProcessDefinitionCreateDTO dto);

    /**
     * 更新草稿态或停用态流程定义（松规则校验，覆写 DRAFT 快照与派生草稿配置）
     */
    ProcessDefinitionDetailVO save(ProcessDefinitionUpdateDTO dto);

    /**
     * 画布发布预校验（只读不落库，全量返回错误与风险警告列表）
     */
    ProcessValidationResultVO validate(ProcessDefinitionValidateDTO dto);

    /**
     * 部署发布流程定义（复用发布强校验全量检查，生成新数字版本快照并清理 DRAFT）
     */
    ProcessDefinitionDetailVO deploy(Integer id, String publishRemark);

    /**
     * 删除从未发布过的草稿流程定义（级联清理 DRAFT 快照与派生配置）
     */
    void remove(Integer id);

    /**
     * 停用已发布流程定义（将当前发布版本回拷为 DRAFT 供继续编辑）
     */
    void stop(Integer id);

    /**
     * 回滚流程定义到指定历史版本（覆盖 DRAFT 并将定义状态重置为草稿）
     */
    ProcessDefinitionDetailVO rollback(ProcessDefinitionRollbackDTO dto);

    /**
     * 查询流程定义详情（不传 version 时：已发布默认读当前版本，草稿/停用读 DRAFT）
     */
    ProcessDefinitionDetailVO info(Integer id, String version);

    /**
     * 分页查询流程定义列表（批量回填创建人昵称与 deletable 标记）
     */
    PageResult<ProcessDefinitionVO> queryPage(ProcessDefinitionQueryDTO query);

    /**
     * 查询已发布可发起的流程定义列表
     */
    List<ProcessDefinitionVO> deployList(String processCategory);

    /**
     * 查询流程定义历史发布版本摘要列表（按版本号数字降序，不含大体积 XML/画布）
     */
    List<ProcessDefinitionVersionVO> versionList(Integer id);

    /**
     * 获取流程发起页渲染信息（起始节点表单结构 + 下一跳候选审批人列表 + 发起抄送配置）
     */
    ProcessStartInfoVO startInfo(Integer id, String version);

    /**
     * 懒加载发起阶段/草稿页手动抄送候选人列表（仅 {@code startEvent.copyScope == specified}，自动剔除当前用户）
     */
    List<UserSelectorVO> startCopyCandidates(Integer id, String version);

    /**
     * 查询可选的 ServiceTask 委托表达式列表
     */
    List<SelectOption> delegateExpressions();

    /**
     * 画布选人策略组实时预览（纯静态求值，不排除当前登录人）
     */
    CandidatePoolPreviewVO previewCandidatePool(CandidatePoolPreviewDTO dto);

}
