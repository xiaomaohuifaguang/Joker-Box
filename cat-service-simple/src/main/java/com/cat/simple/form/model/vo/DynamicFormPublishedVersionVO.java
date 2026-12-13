package com.cat.simple.form.model.vo;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.experimental.Accessors;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 已发布动态表单及其历史版本列表视图对象
 */
@Data
@Accessors(chain = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
@Schema(description = "已发布表单及其历史版本")
public class DynamicFormPublishedVersionVO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "表单 ID")
    private String formId;

    @Schema(description = "表单名称")
    private String formName;

    @Schema(description = "最新已发布版本号")
    private String latestVersion;

    @Schema(description = "历史发布版本列表（按版本号降序）")
    private List<VersionItem> versions;

    /**
     * 单个发布版本摘要
     */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Accessors(chain = true)
    @Schema(description = "表单发布版本摘要")
    public static class VersionItem implements Serializable {

        @Serial
        private static final long serialVersionUID = 1L;

        @Schema(description = "版本号")
        private String version;

        @Schema(description = "发布时间")
        private LocalDateTime publishTime;

    }

}
