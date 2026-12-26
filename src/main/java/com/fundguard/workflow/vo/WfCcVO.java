package com.fundguard.workflow.vo;

import com.fundguard.workflow.entity.WfCc;

import java.time.LocalDateTime;

public record WfCcVO(
        Long id,
        Long instanceId,
        String bizType,
        String bizNo,
        String title,
        String senderName,
        String receiverRole,
        String receiverUserId,
        String receiverName,
        Integer readFlag,
        LocalDateTime createdAt,
        LocalDateTime readAt
) {
    public static WfCcVO from(WfCc cc) {
        return new WfCcVO(
                cc.getId(),
                cc.getInstanceId(),
                cc.getBizType(),
                cc.getBizNo(),
                cc.getTitle(),
                cc.getSenderName(),
                cc.getReceiverRole(),
                cc.getReceiverUserId(),
                cc.getReceiverName(),
                cc.getReadFlag(),
                cc.getCreatedAt(),
                cc.getReadAt()
        );
    }
}
