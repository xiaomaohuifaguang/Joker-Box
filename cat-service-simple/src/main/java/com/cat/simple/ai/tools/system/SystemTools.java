package com.cat.simple.ai.tools.system;

import com.cat.common.exception.BaseBusinessException;
import com.cat.simple.ai.model.vo.AiToolUserInfoVO;
import com.cat.simple.system.model.vo.OrgVO;
import com.cat.simple.system.model.vo.RoleVO;
import com.cat.simple.system.model.vo.UserExtendVO;
import com.cat.simple.system.model.vo.UserVO;
import com.cat.simple.system.service.UserService;
import dev.langchain4j.agent.tool.Tool;
import dev.langchain4j.invocation.InvocationParameters;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.time.DayOfWeek;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;

/**
 * AI 系统信息工具（提供当前时间与当前登录用户上下文查询能力）
 */
@Component
@RequiredArgsConstructor
public class SystemTools {

    private static final DateTimeFormatter DATE_TIME_FMT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private static final Map<DayOfWeek, String> WEEKDAY_CN = Map.of(
            DayOfWeek.MONDAY, "星期一",
            DayOfWeek.TUESDAY, "星期二",
            DayOfWeek.WEDNESDAY, "星期三",
            DayOfWeek.THURSDAY, "星期四",
            DayOfWeek.FRIDAY, "星期五",
            DayOfWeek.SATURDAY, "星期六",
            DayOfWeek.SUNDAY, "星期日"
    );

    private final UserService userService;

    /**
     * 获取当前服务器日期、时间与星期几
     */
    @Tool("获取当前日期和时间。当用户询问'现在几点''今天几号''今天周几'等时间相关问题时调用此工具。")
    public String getCurrentTime() {
        ZonedDateTime zdt = ZonedDateTime.now();
        String weekday = WEEKDAY_CN.get(zdt.getDayOfWeek());
        return String.format("%s %s", zdt.format(DATE_TIME_FMT), weekday);
    }

    /**
     * 获取当前对话用户的安全资料、角色与机构信息（仅允许通过上下文中的 userId 查询本人信息）
     */
    @Tool("获取当前用户信息。当用户询问'我是谁''你认识我吗''我的角色''我的机构'，注意仅能获取当前用户信息")
    public AiToolUserInfoVO getUserInfo(InvocationParameters parameters) {
        String userIdStr = parameters == null ? null : parameters.get("userId");
        if (!StringUtils.hasText(userIdStr)) {
            throw new BaseBusinessException("工具上下文中缺少 userId");
        }
        int userId;
        try {
            userId = Integer.parseInt(userIdStr.trim());
        } catch (NumberFormatException ex) {
            throw new BaseBusinessException("工具上下文中 userId 格式非法");
        }

        UserVO user = userService.getUserInfo(userId);
        List<RoleVO> roles = userService.getRolesByUserId(userId);
        List<OrgVO> orgs = userService.getOrgsByUserId(userId);

        boolean isAdmin = roles != null && roles.stream().anyMatch(r -> "1".equals(r.getAdmin()));
        UserExtendVO extend = user.getUserExtend();

        AiToolUserInfoVO vo = new AiToolUserInfoVO()
                .setUsername(user.getUsername())
                .setNickname(user.getNickname())
                .setAdmin(isAdmin)
                .setRoles(roles == null ? List.of() : roles.stream().map(RoleVO::getName).toList())
                .setOrgs(orgs == null ? List.of() : orgs.stream().map(OrgVO::getName).toList());
        if (extend != null) {
            if (StringUtils.hasText(extend.getSex())) {
                vo.setSex(extend.getSex());
            }
            vo.setMail(extend.getMail());
            vo.setPhone(extend.getPhone() == null ? null : String.valueOf(extend.getPhone()));
        }
        return vo;
    }

}
