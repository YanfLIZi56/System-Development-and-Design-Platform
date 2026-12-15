package com.sddp.ai;

import com.sddp.engine.model.DesignDraft;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Spring AI 通道。
 *
 * <p>与 {@link LlmGateway} 的区别：走 Spring AI 的 ChatClient 抽象，可换任意 Spring AI 支持的模型
 * （OpenAI / Azure / Ollama / 百炼…），代价是需要在 application.yml 配 spring.ai.* 。
 * 解析复用 {@link LlmGateway#parse(String)}，保证两条通道输出结构完全一致，效果可直接对比。
 *
 * <p>只有把 sddp.ai.mode 设为 spring-ai 时才装配，避免默认启动就要求模型配置。
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "sddp.ai", name = "mode", havingValue = "spring-ai")
public class SpringAiGateway implements AiGateway {

    private final ObjectProvider<ChatModel> chatModelProvider;
    private final LlmGateway parser;
    private final AiProperties props;

    @Override
    public String mode() {
        return "SPRING_AI";
    }

    @Override
    public boolean available() {
        return chatModelProvider.getIfAvailable() != null;
    }

    @Override
    public DesignDraft draft(String requirementText, String projectName) {
        ChatModel model = chatModelProvider.getIfAvailable();
        if (model == null) {
            throw new IllegalStateException("未找到 ChatModel，请检查 spring.ai.openai.* 配置");
        }
        String content = ChatClient.builder(model).build()
                .prompt()
                .system(DesignPrompt.SYSTEM)
                .user(DesignPrompt.user(projectName, requirementText))
                .call()
                .content();
        log.debug("Spring AI 返回 {} 字", content == null ? 0 : content.length());
        return parser.parse(content);
    }
}