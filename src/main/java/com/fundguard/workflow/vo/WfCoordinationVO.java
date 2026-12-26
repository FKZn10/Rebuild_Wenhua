package com.fundguard.workflow.vo;

import com.fundguard.workflow.entity.WfCoordination;

import java.time.LocalDateTime;

public record WfCoordinationVO(
        Long id,
        Long instanceId,
        Long parentTaskId,
        String bizNo,
        String title,
        String requesterUserId,
        String requesterName,
        String targetRole,
        String targetUserId,
        String targetName,
        String requestComment,
        String feedbackComment,
        String status,
        LocalDateTime createdAt,
        LocalDateTime repliedAt
) {
    public static WfCoordinationVO from(WfCoordination coord) {
        return new WfCoordinationVO(
                coord.getId(),
                coord.getInstanceId(),
                coord.getParentTaskId(),
                coord.getBizNo(),
                coord.getTitle(),
                coord.getRequesterUserId(),
                coord.getRequesterName(),
                coord.getTargetRole(),
                coord.getTargetUserId(),
                coord.getTargetName(),
                coord.getRequestComment(),
                coord.getFeedbackComment(),
                coord.getStatus(),
                coord.getCreatedAt(),
                coord.getRepliedAt()
        );
    }
}
