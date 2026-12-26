package com.fundguard.workflow.controller;

import com.fundguard.common.api.CommonResponse;
import com.fundguard.common.api.PageResult;
import com.fundguard.common.auth.AllowedRoles;
import com.fundguard.workflow.dto.WorkflowRequests.*;
import com.fundguard.workflow.service.WorkflowEngineService;
import com.fundguard.workflow.vo.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

import static com.fundguard.domain.enums.Role.ADMIN;
import static com.fundguard.domain.enums.Role.AUDIT;
import static com.fundguard.domain.enums.Role.OPERATOR;

/** 通用会签引擎与待办中心接口。 */
@RestController
@RequestMapping("/api/v1/workflows")
@RequiredArgsConstructor
public class WorkflowController {

    private final WorkflowEngineService workflowService;

    @GetMapping("/definitions")
    public CommonResponse<List<WfDefinitionVO>> definitions() {
        return CommonResponse.ok(workflowService.definitions());
    }

    @PutMapping("/nodes/{nodeId}")
    @AllowedRoles(ADMIN)
    public CommonResponse<WfNodeVO> updateNode(@PathVariable long nodeId,
                                               @Valid @RequestBody UpdateNodeRequest request) {
        return CommonResponse.ok(workflowService.updateNode(nodeId, request));
    }

    @GetMapping("/instances")
    public CommonResponse<PageResult<WfInstanceVO>> instances(
            @RequestParam(defaultValue = "1") @Positive int page,
            @RequestParam(defaultValue = "20") @Positive int size,
            @RequestParam(required = false) String bizType,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Long projectId) {
        return CommonResponse.ok(workflowService.instances(page, size, bizType, status, keyword, projectId));
    }

    @GetMapping("/instances/{id}")
    public CommonResponse<WfInstanceDetailVO> instanceDetail(@PathVariable long id) {
        return CommonResponse.ok(workflowService.instanceDetail(id));
    }

    @GetMapping("/instances/by-biz")
    public CommonResponse<WfInstanceDetailVO> instanceByBiz(
            @RequestParam String bizType,
            @RequestParam long bizId) {
        return CommonResponse.ok(workflowService.instanceByBiz(bizType, bizId));
    }

    @GetMapping("/tasks/todo")
    public CommonResponse<List<WfTaskVO>> todoTasks(
            @RequestParam(required = false) String role,
            @RequestParam(required = false) String keyword) {
        return CommonResponse.ok(workflowService.todoTasks(role, keyword));
    }

    @GetMapping("/tasks/done")
    public CommonResponse<List<WfTaskVO>> doneTasks(
            @RequestParam(required = false) String role,
            @RequestParam(required = false) String keyword) {
        return CommonResponse.ok(workflowService.doneTasks(role, keyword));
    }

    @GetMapping("/tasks/sent")
    public CommonResponse<List<WfInstanceVO>> sentInstances(
            @RequestParam(required = false) String initiatorId,
            @RequestParam(required = false) String role,
            @RequestParam(required = false) String keyword) {
        return CommonResponse.ok(workflowService.sentInstances(initiatorId, role, keyword));
    }

    @GetMapping("/coordinations/pending")
    public CommonResponse<List<WfCoordinationVO>> pendingCoordinations(
            @RequestParam(required = false) String role,
            @RequestParam(required = false) String keyword) {
        return CommonResponse.ok(workflowService.pendingCoordinations(role, keyword));
    }

    @GetMapping("/coordinations/done")
    public CommonResponse<List<WfCoordinationVO>> doneCoordinations(
            @RequestParam(required = false) String role,
            @RequestParam(required = false) String keyword) {
        return CommonResponse.ok(workflowService.doneCoordinations(role, keyword));
    }

    @GetMapping("/cc")
    public CommonResponse<List<WfCcVO>> ccList(
            @RequestParam(required = false) String role,
            @RequestParam(required = false) Boolean unreadOnly) {
        return CommonResponse.ok(workflowService.ccList(role, unreadOnly));
    }

    @PostMapping("/cc/{id}/read")
    public CommonResponse<WfCcVO> markCcRead(@PathVariable long id) {
        return CommonResponse.ok(workflowService.markCcRead(id));
    }

    @PostMapping("/tasks/{taskId}/approve")
    public CommonResponse<WfInstanceDetailVO> approveTask(
            @PathVariable long taskId,
            @Valid @RequestBody(required = false) ApproveTaskRequest request) {
        return CommonResponse.ok(workflowService.approveTask(taskId, request));
    }

    @PostMapping("/tasks/{taskId}/reject")
    public CommonResponse<WfInstanceDetailVO> rejectTask(
            @PathVariable long taskId,
            @Valid @RequestBody(required = false) RejectTaskRequest request) {
        return CommonResponse.ok(workflowService.rejectTask(taskId, request));
    }

    @PostMapping("/tasks/{taskId}/return")
    public CommonResponse<WfInstanceDetailVO> returnTask(
            @PathVariable long taskId,
            @Valid @RequestBody ReturnTaskRequest request) {
        return CommonResponse.ok(workflowService.returnTask(taskId, request));
    }

    @PostMapping("/tasks/{taskId}/communicate")
    public CommonResponse<WfInstanceDetailVO> communicate(
            @PathVariable long taskId,
            @Valid @RequestBody CommunicateTaskRequest request) {
        return CommonResponse.ok(workflowService.communicate(taskId, request));
    }

    @PostMapping("/coordinations/{coordId}/reply")
    public CommonResponse<WfCoordinationVO> replyCoordination(
            @PathVariable long coordId,
            @Valid @RequestBody ReplyCoordinationRequest request) {
        return CommonResponse.ok(workflowService.replyCoordination(coordId, request));
    }

    @PostMapping("/instances/{id}/void")
    @AllowedRoles(ADMIN)
    public CommonResponse<WfInstanceDetailVO> voidInstance(
            @PathVariable long id,
            @Valid @RequestBody(required = false) VoidInstanceRequest request) {
        return CommonResponse.ok(workflowService.voidInstance(id, request));
    }

    @PostMapping("/instances/{id}/reassign")
    @AllowedRoles(ADMIN)
    public CommonResponse<WfInstanceDetailVO> reassignTask(
            @PathVariable long id,
            @Valid @RequestBody ReassignTaskRequest request) {
        return CommonResponse.ok(workflowService.reassignTask(id, request));
    }

    @PostMapping("/instances/{id}/push-audit")
    @AllowedRoles({ADMIN, AUDIT, OPERATOR})
    public CommonResponse<WfInstanceVO> pushAudit(@PathVariable long id) {
        return CommonResponse.ok(workflowService.pushAudit(id));
    }
}
