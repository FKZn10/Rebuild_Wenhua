package com.fundguard.workflow.vo;

import com.fundguard.workflow.entity.WfInstance;
import com.fundguard.workflow.entity.WfTask;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record WfTaskVO(
        Long id,
        Long instanceId,
        String instanceNo,
        String bizType,
        Long bizId,
        String bizNo,
        String title,
        BigDecimal amount,
        String initiatorName,
        String instanceStatus,
        Long nodeId,
        Integer stepOrder,
        String nodeCode,
        String nodeName,
        String approvalMode,
        String assigneeRole,
        String assigneeUserId,
        String assigneeName,
        String status,
        String actionComment,
        String editableFields,
        String fieldPayload,
        Integer readFlag,
        LocalDateTime createdAt,
        LocalDateTime handledAt
) {
    public static WfTaskVO from(WfTask task, WfInstance inst) {
        return new WfTaskVO(
                task.getId(),
                task.getInstanceId(),
                inst != null ? inst.getInstanceNo() : null,
                inst != null ? inst.getBizType() : null,
                inst != null ? inst.getBizId() : null,
                inst != null ? inst.getBizNo() : null,
                inst != null ? inst.getTitle() : null,
                inst != null ? inst.getAmount() : null,
                inst != null ? inst.getInitiatorName() : null,
                inst != null ? inst.getStatus() : null,
                task.getNodeId(),
                task.getStepOrder(),
                task.getNodeCode(),
                task.getNodeName(),
                task.getApprovalMode(),
                task.getAssigneeRole(),
                task.getAssigneeUserId(),
                task.getAssigneeName(),
                task.getStatus(),
                task.getActionComment(),
                task.getEditableFields(),
                task.getFieldPayload(),
                task.getReadFlag(),
                task.getCreatedAt(),
                task.getHandledAt()
        );
    }
}
