package com.fundguard.workflow.vo;

import com.fundguard.workflow.entity.WfNode;

import java.math.BigDecimal;

public record WfNodeVO(
        Long id,
        Long definitionId,
        Integer stepOrder,
        String nodeCode,
        String nodeName,
        String approvalMode,
        String assigneeRoles,
        BigDecimal minAmount,
        BigDecimal maxAmount,
        String editableFields,
        Integer allowCoordination,
        Integer allowReturn
) {
    public static WfNodeVO from(WfNode node) {
        return new WfNodeVO(
                node.getId(),
                node.getDefinitionId(),
                node.getStepOrder(),
                node.getNodeCode(),
                node.getNodeName(),
                node.getApprovalMode(),
                node.getAssigneeRoles(),
                node.getMinAmount(),
                node.getMaxAmount(),
                node.getEditableFields(),
                node.getAllowCoordination(),
                node.getAllowReturn()
        );
    }
}
