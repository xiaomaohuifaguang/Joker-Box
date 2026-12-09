package com.cat.simple.file.enums;

import lombok.Getter;

/**
 * 文件条目类型（对应 cat_file_info.type 字段取值）
 */
@Getter
public enum FileTypeEnum {

    FILE("file"),
    FOLDER("folder");

    private final String code;

    FileTypeEnum(String code) {
        this.code = code;
    }

}
