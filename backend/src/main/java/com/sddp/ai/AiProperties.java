package com.sddp.ai;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/** AI 通道配置。默认 heuristic（离线确定性），可切 llm（OpenAI 兼容）或 spring-ai。 */
@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "sddp.ai")
public class AiProperties {
    /** heuristic | llm | spring-ai */
    private String mode = "heuristic";
    private String baseUrl = "https://api.deepseek.com/v1";
    private String model = "deepseek-chat";
    private String apiKey = "";
    private int timeoutSeconds = 90;

    public boolean llmConfigured() {
        return apiKey != null && !apiKey.isBlank();
    }
}
