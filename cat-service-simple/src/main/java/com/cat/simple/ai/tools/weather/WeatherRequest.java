package com.cat.simple.ai.tools.weather;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * AI 天气查询工具入参
 */
@Data
@Schema(description = "天气查询工具入参")
public class WeatherRequest {

    @Schema(description = "城市名称，支持中文和拼音，如北京、beijing")
    public String city;

    public WeatherRequest() {
    }

}
