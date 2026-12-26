package com.fundguard.workflow.vo;

import com.fundguard.workflow.entity.WfInstance;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record WfInstanceVO(
        Long id,
        String instanceNo,
        Long definitionId,
        String definitionCode,
        String bizType,
        Long bizId,
        String bizNo,
        String title,
        Long projectId,
        BigDecimal amount,
        String status,
        Integer currentStep,
        String currentNodeName,
        String initiatorId,
        String initiatorName,
        Integer needAuditPush,
        String auditPushStatus,
        LocalDateTime createdAt,
        LocalDateTime finishedAt
) {
    public static WfInstanceVO from(WfInstance inst) {
        return new WfInstanceVO(
                inst.getId(),
                inst.getInstanceNo(),
                inst.getDefinitionId(),
                inst.getDefinitionCode(),
                inst.getBizType(),
                inst.getBizId(),
                inst.getBizNo(),
                inst.getTitle(),
                inst.getProjectId(),
                inst.getAmount(),
                inst.getStatus(),
                inst.getCurrentStep(),
                inst.getCurrentNodeName(),
                inst.getInitiatorId(),
                inst.getInitiatorName(),
                inst.getNeedAuditPush(),
                inst.getAuditPushStatus(),
                inst.getCreatedAt(),
                inst.getFinishedAt()
        );
    }
}
