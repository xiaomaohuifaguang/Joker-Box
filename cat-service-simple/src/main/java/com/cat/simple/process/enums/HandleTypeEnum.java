package com.cat.simple.process.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

import java.util.Arrays;

/**
 * 流程处理动作类型枚举（落库 {@code cat_process_handle_info.handle_type}）
 */
@Getter
@AllArgsConstructor
public enum HandleTypeEnum {

    APPLY("apply", "申请"),
    PASS("pass", "通过"),
    AUTO_PASS("auto_pass", "自动通过"),
    REJECT("reject", "拒绝"),
    BACK("back", "驳回"),
    CLAIM("claim", "认领"),
    TRANSFER("transfer", "转办"),
    DELEGATE("delegate", "委派"),
    RESOLVE_DELEGATE("resolve_delegate", "回复委派"),
    ADD_SIGN("add_sign", "加签"),
    COPY("copy", "抄送");

    private final String code;
    private final String name;

    public static HandleTypeEnum of(String code) {
        if (code == null || code.isBlank()) {
            return null;
        }
        return Arrays.stream(values())
                .filter(e -> e.code.equals(code))
                .findFirst()
                .orElse(null);
    }

}
