package ${domainFullPackage}.model.dto;

import com.cat.common.model.page.PageQuery;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.experimental.Accessors;

import java.io.Serial;

/**
 * ${tableComment}分页查询参数
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Accessors(chain = true)
@Schema(description = "${tableComment}分页查询参数")
public class ${entityName}QueryDTO extends PageQuery {

    @Serial
    private static final long serialVersionUID = 1L;

}
