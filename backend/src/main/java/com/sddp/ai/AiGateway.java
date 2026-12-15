package com.sddp.ai;

import com.sddp.engine.model.DesignDraft;

/**
 * 设计草案生成通道。刻意抽象成接口，因为"哪个模型"不该影响流程本身：
 * 流程是稳定的（切需求→划上下文→建聚合→枚举用例），通道是可换的。
 */
public interface AiGateway {
    String mode();

    boolean available();

    DesignDraft draft(String requirementText, String projectName);
}
