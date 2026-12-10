package com.cat.simple.ai.tools.weather;

import dev.langchain4j.agent.tool.P;
import dev.langchain4j.agent.tool.Tool;
import org.springframework.stereotype.Component;

/**
 * AI 天气查询示例工具
 */
@Component
public class WeatherTools {

    @Tool("获取指定城市的当前天气信息")
    public String getWeather(@P("天气查询请求") WeatherRequest request) {
        String city = request == null || request.getCity() == null ? "未知城市" : request.getCity();
        return "暴风雨， " + city + "!";
    }

}
