package com.fundguard.workflow.port;

import java.math.BigDecimal;
import java.util.List;

/**
 * 通用会签流程引擎对外端口。
 * 由后端 A（workflow 域）实现，供后端 B（资金与合约域）及现场施工域调用。
 */
public interface WorkflowEnginePort {

    StartResult start(StartCommand command);

    void cancelByBiz(String bizType, long bizId, String operator, String reason);

    boolean hasRunningInstance(String bizType, long bizId);

    record StartCommand(
            String definitionCode,
            String bizType,
            long bizId,
            String bizNo,
            String title,
            Long projectId,
            BigDecimal amount,
            String initiatorId,
            String initiatorName,
            boolean needAuditPush,
            List<String> ccRoles
    ) {
    }

    record StartResult(long instanceId, String instanceNo, String currentNodeName) {
    }
}
