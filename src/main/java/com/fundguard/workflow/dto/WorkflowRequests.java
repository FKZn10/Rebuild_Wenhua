package com.fundguard.workflow.dto;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/** 流程引擎请求参数定义。 */
public final class WorkflowRequests {
    private WorkflowRequests() {}

    public record UpdateNodeRequest(
            String approvalMode,
            String assigneeRoles,
            @PositiveOrZero @Digits(integer = 16, fraction = 2) BigDecimal minAmount,
            @PositiveOrZero @Digits(integer = 16, fraction = 2) BigDecimal maxAmount,
            @Size(max = 255) String editableFields
    ) {}

    public record ApproveTaskRequest(
            @Size(max = 500) String comment,
            Map<String, Object> fieldValues,
            List<String> ccRoles
    ) {}

    public record RejectTaskRequest(
            @Size(max = 500) String comment
    ) {}

    public record ReturnTaskRequest(
            @NotBlank String returnTarget,
            @Size(max = 500) String comment
    ) {}

    public record CommunicateTaskRequest(
            @NotEmpty List<String> targetRoles,
            @NotBlank @Size(max = 500) String comment
    ) {}

    public record ReplyCoordinationRequest(
            @NotBlank @Size(max = 500) String feedbackComment
    ) {}

    public record VoidInstanceRequest(
            @Size(max = 500) String comment
    ) {}

    public record ReassignTaskRequest(
            @NotNull Long taskId,
            @NotBlank String targetRole,
            @Size(max = 500) String comment
    ) {}
}
