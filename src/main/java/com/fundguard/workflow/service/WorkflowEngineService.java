package com.fundguard.workflow.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fundguard.common.api.PageResult;
import com.fundguard.common.auth.AuthContext;
import com.fundguard.common.auth.JwtTokenService;
import com.fundguard.common.exception.BizException;
import com.fundguard.common.exception.ErrorCode;
import com.fundguard.domain.entity.ApprovalRecord;
import com.fundguard.domain.entity.OutboxEvent;
import com.fundguard.domain.enums.ApprovalAction;
import com.fundguard.domain.enums.OutboxStatus;
import com.fundguard.domain.enums.Role;
import com.fundguard.domain.vo.AuthUserVO;
import com.fundguard.mapper.ApprovalRecordMapper;
import com.fundguard.mapper.OutboxEventMapper;
import com.fundguard.service.BusinessNumbers;
import com.fundguard.service.Checks;
import com.fundguard.workflow.dto.WorkflowRequests.*;
import com.fundguard.workflow.entity.*;
import com.fundguard.workflow.mapper.*;
import com.fundguard.workflow.port.WorkflowBizCallback;
import com.fundguard.workflow.port.WorkflowEnginePort;
import com.fundguard.workflow.vo.*;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

import static com.fundguard.service.BusinessNumbers.Kind.WORKFLOW;
import static org.springframework.util.StringUtils.hasText;

/**
 * 通用审批与会签流程引擎。
 * 职责严格收敛于流程编排、节点路由、会签并发控制、字段白名单校验与事务内回调，不参与任何资金余额计算。
 */
@Service
public class WorkflowEngineService implements WorkflowEnginePort {

    public static final String STATUS_RUNNING = "RUNNING";
    public static final String STATUS_APPROVED = "APPROVED";
    public static final String STATUS_REJECTED = "REJECTED";
    public static final String STATUS_RETURNED = "RETURNED";
    public static final String STATUS_WITHDRAWN = "WITHDRAWN";
    public static final String STATUS_VOIDED = "VOIDED";

    public static final String TASK_PENDING = "PENDING";
    public static final String TASK_COMMUNICATING = "COMMUNICATING";
    public static final String TASK_APPROVED = "APPROVED";
    public static final String TASK_REJECTED = "REJECTED";
    public static final String TASK_RETURNED = "RETURNED";
    public static final String TASK_CANCELED = "CANCELED";

    public static final String COORD_PENDING = "PENDING";
    public static final String COORD_REPLIED = "REPLIED";
    public static final String COORD_CANCELED = "CANCELED";

    public static final String MODE_SERIAL = "SERIAL";
    public static final String MODE_PARALLEL_ALL = "PARALLEL_ALL";
    public static final String MODE_OR_ANY = "OR_ANY";

    private static final Set<String> VALID_MODES = Set.of(MODE_SERIAL, MODE_PARALLEL_ALL, MODE_OR_ANY);
    private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() {};

    private final WfDefinitionMapper definitionMapper;
    private final WfNodeMapper nodeMapper;
    private final WfInstanceMapper instanceMapper;
    private final WfTaskMapper taskMapper;
    private final WfCoordinationMapper coordinationMapper;
    private final WfCcMapper ccMapper;
    private final ApprovalRecordMapper approvalRecordMapper;
    private final OutboxEventMapper outboxEventMapper;
    private final BusinessNumbers businessNumbers;
    private final JwtTokenService jwtTokenService;
    private final ObjectMapper objectMapper;
    private final List<WorkflowBizCallback> callbacks;

    public WorkflowEngineService(
            WfDefinitionMapper definitionMapper,
            WfNodeMapper nodeMapper,
            WfInstanceMapper instanceMapper,
            WfTaskMapper taskMapper,
            WfCoordinationMapper coordinationMapper,
            WfCcMapper ccMapper,
            ApprovalRecordMapper approvalRecordMapper,
            OutboxEventMapper outboxEventMapper,
            BusinessNumbers businessNumbers,
            JwtTokenService jwtTokenService,
            ObjectMapper objectMapper,
            @Lazy List<WorkflowBizCallback> callbacks) {
        this.definitionMapper = definitionMapper;
        this.nodeMapper = nodeMapper;
        this.instanceMapper = instanceMapper;
        this.taskMapper = taskMapper;
        this.coordinationMapper = coordinationMapper;
        this.ccMapper = ccMapper;
        this.approvalRecordMapper = approvalRecordMapper;
        this.outboxEventMapper = outboxEventMapper;
        this.businessNumbers = businessNumbers;
        this.jwtTokenService = jwtTokenService;
        this.objectMapper = objectMapper;
        this.callbacks = callbacks;
    }

    /* ==================== WorkflowEnginePort 端口实现 ==================== */

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public StartResult start(StartCommand command) {
        if (command == null || !hasText(command.definitionCode()) || !hasText(command.bizType())
                || !hasText(command.bizNo()) || !hasText(command.title())) {
            throw new BizException(ErrorCode.INVALID_ARGUMENT, "流程启动参数不完整");
        }
        var definition = Checks.requireFound(
                definitionMapper.selectOne(Wrappers.<WfDefinition>lambdaQuery()
                        .eq(WfDefinition::getCode, command.definitionCode().strip())
                        .eq(WfDefinition::getActive, 1)
                        .last("LIMIT 1")),
                "流程模板");

        BigDecimal amount = command.amount() == null ? BigDecimal.ZERO : command.amount();
        var template = templateNodes(definition.getId());
        var matchedByStep = matchedNodesByStep(template, amount);
        if (matchedByStep.isEmpty()) {
            throw new BizException(ErrorCode.INVALID_STATE, "未命中任何有效审批节点，禁止自动通过");
        }

        int firstStep = matchedByStep.firstKey();
        List<WfNode> firstNodes = matchedByStep.get(firstStep);
        validateStepHasRoles(firstNodes);

        var currentUser = AuthContext.current();
        String initiatorId = hasText(command.initiatorId()) ? command.initiatorId().strip()
                : (currentUser != null ? currentUser.userId() : "1001");
        String initiatorName = hasText(command.initiatorName()) ? command.initiatorName().strip()
                : (currentUser != null ? currentUser.displayName() : "系统");

        LocalDateTime now = LocalDateTime.now();
        String instanceNo = businessNumbers.next(WORKFLOW);

        var instance = new WfInstance();
        instance.setInstanceNo(instanceNo);
        instance.setDefinitionId(definition.getId());
        instance.setNodeSnapshot(toJson(template));
        instance.setDefinitionCode(definition.getCode());
        instance.setBizType(command.bizType().strip());
        instance.setBizId(command.bizId());
        instance.setBizNo(command.bizNo().strip());
        instance.setTitle(truncate(command.title().strip(), 200));
        instance.setProjectId(command.projectId());
        instance.setAmount(amount);
        instance.setInitialAmount(amount);
        instance.setStatus(STATUS_RUNNING);
        instance.setCurrentStep(firstStep);
        instance.setCurrentNodeName(joinNodeNames(firstNodes));
        instance.setInitiatorId(truncate(initiatorId, 32));
        instance.setInitiatorName(truncate(initiatorName, 64));
        instance.setNeedAuditPush(command.needAuditPush() ? 1 : 0);
        instance.setAuditPushStatus("NONE");
        instance.setVersion(0);
        instance.setCreatedAt(now);
        instanceMapper.insert(instance);

        createTasksForStep(instance, firstNodes, now);
        insertCcRecords(instance, initiatorName, command.ccRoles(), now);
        recordApproval(instance, ApprovalAction.SUBMIT, "DRAFT", STATUS_RUNNING, initiatorName,
                "发起会签流程：" + instance.getCurrentNodeName(), now);

        return new StartResult(instance.getId(), instanceNo, instance.getCurrentNodeName());
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void cancelByBiz(String bizType, long bizId, String operator, String reason) {
        var running = instanceMapper.selectList(Wrappers.<WfInstance>lambdaQuery()
                .eq(WfInstance::getBizType, bizType)
                .eq(WfInstance::getBizId, bizId)
                .eq(WfInstance::getStatus, STATUS_RUNNING));
        LocalDateTime now = LocalDateTime.now();
        String op = hasText(operator) ? operator.strip() : Checks.operator(null);
        for (var inst : running) {
            var locked = instanceMapper.lockById(inst.getId());
            if (locked == null || !STATUS_RUNNING.equals(locked.getStatus())) {
                continue;
            }
            cancelOpenTasks(locked.getId(), null, null, now);
            cancelOpenCoordinations(locked.getId(), now);
            locked.setStatus(STATUS_WITHDRAWN);
            locked.setFinishedAt(now);
            locked.setUpdatedAt(null);
            Checks.requireUpdated(instanceMapper.updateById(locked));
            recordApproval(locked, ApprovalAction.WITHDRAW, STATUS_RUNNING, STATUS_WITHDRAWN, op,
                    hasText(reason) ? reason.strip() : "业务单据撤回，流程自动终止", now);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public boolean hasRunningInstance(String bizType, long bizId) {
        return instanceMapper.selectCount(Wrappers.<WfInstance>lambdaQuery()
                .eq(WfInstance::getBizType, bizType)
                .eq(WfInstance::getBizId, bizId)
                .eq(WfInstance::getStatus, STATUS_RUNNING)) > 0;
    }

    /* ==================== 模板与节点管理 ==================== */

    @Transactional(readOnly = true)
    public List<WfDefinitionVO> definitions() {
        var defs = definitionMapper.selectList(Wrappers.<WfDefinition>lambdaQuery()
                .orderByAsc(WfDefinition::getId));
        var allNodes = nodeMapper.selectList(Wrappers.<WfNode>lambdaQuery()
                .orderByAsc(WfNode::getDefinitionId, WfNode::getStepOrder, WfNode::getId));
        var nodesByDef = allNodes.stream().collect(Collectors.groupingBy(
                WfNode::getDefinitionId,
                Collectors.mapping(WfNodeVO::from, Collectors.toList())));
        return defs.stream()
                .map(def -> WfDefinitionVO.from(def, nodesByDef.getOrDefault(def.getId(), List.of())))
                .toList();
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public WfNodeVO updateNode(long nodeId, UpdateNodeRequest req) {
        requireAdminIfAuthenticated();
        var node = Checks.requireFound(nodeMapper.selectById(nodeId), "流程节点");
        if (req == null) {
            throw new BizException(ErrorCode.INVALID_ARGUMENT, "节点更新内容不能为空");
        }
        String approvalMode = hasText(req.approvalMode())
                ? req.approvalMode().strip().toUpperCase(Locale.ROOT) : node.getApprovalMode();
        if (!VALID_MODES.contains(approvalMode)) {
            throw new BizException(ErrorCode.INVALID_ARGUMENT, "不支持的审批方式：" + approvalMode);
        }
        String assigneeRoles = hasText(req.assigneeRoles())
                ? normalizeRoles(req.assigneeRoles()) : node.getAssigneeRoles();
        if (parseRoles(assigneeRoles).isEmpty()) {
            throw new BizException(ErrorCode.INVALID_ARGUMENT, "审批角色不能为空");
        }
        if (MODE_SERIAL.equals(approvalMode) && parseRoles(assigneeRoles).size() != 1) {
            throw new BizException(ErrorCode.INVALID_ARGUMENT, "串行节点只能选择一个办理岗位");
        }
        if (req.minAmount() != null && req.maxAmount() != null
                && req.minAmount().compareTo(req.maxAmount()) >= 0) {
            throw new BizException(ErrorCode.INVALID_ARGUMENT, "生效金额下限必须小于上限");
        }
        String editableFields = hasText(req.editableFields()) ? req.editableFields().strip() : null;

        Checks.requireUpdated(nodeMapper.update(null, Wrappers.<WfNode>lambdaUpdate()
                .eq(WfNode::getId, nodeId)
                .set(WfNode::getApprovalMode, approvalMode)
                .set(WfNode::getAssigneeRoles, assigneeRoles)
                .set(WfNode::getMinAmount, req.minAmount())
                .set(WfNode::getMaxAmount, req.maxAmount())
                .set(WfNode::getEditableFields, editableFields)));
        return WfNodeVO.from(nodeMapper.selectById(nodeId));
    }

    /* ==================== 实例与待办查询 ==================== */

    @Transactional(readOnly = true)
    public PageResult<WfInstanceVO> instances(int page, int size, String bizType, String status,
                                              String keyword, Long projectId) {
        var wrapper = Wrappers.<WfInstance>lambdaQuery()
                .eq(hasText(bizType), WfInstance::getBizType, hasText(bizType) ? bizType.strip() : null)
                .eq(hasText(status), WfInstance::getStatus, hasText(status) ? status.strip() : null)
                .eq(projectId != null, WfInstance::getProjectId, projectId)
                .and(hasText(keyword), q -> q.like(WfInstance::getInstanceNo, keyword.strip())
                        .or().like(WfInstance::getBizNo, keyword.strip())
                        .or().like(WfInstance::getTitle, keyword.strip())
                        .or().like(WfInstance::getInitiatorName, keyword.strip()))
                .orderByDesc(WfInstance::getCreatedAt, WfInstance::getId);
        restrictVisibility(wrapper);
        var result = instanceMapper.selectPage(new Page<>(page, size), wrapper);
        var rows = result.getRecords().stream().map(WfInstanceVO::from).toList();
        return new PageResult<>(rows, result.getTotal());
    }

    @Transactional(readOnly = true)
    public WfInstanceDetailVO instanceDetail(long instanceId) {
        var instance = Checks.requireFound(instanceMapper.selectById(instanceId), "流程实例");
        requireVisible(instanceId);
        return buildDetail(instance);
    }

    @Transactional(readOnly = true)
    public WfInstanceDetailVO instanceByBiz(String bizType, long bizId) {
        if (!hasText(bizType)) {
            throw new BizException(ErrorCode.INVALID_ARGUMENT, "bizType 不能为空");
        }
        var instance = instanceMapper.selectOne(Wrappers.<WfInstance>lambdaQuery()
                .eq(WfInstance::getBizType, bizType.strip())
                .eq(WfInstance::getBizId, bizId)
                .orderByDesc(WfInstance::getId)
                .last("LIMIT 1"));
        if (instance == null) return null;
        requireVisible(instance.getId());
        return buildDetail(instance);
    }

    @Transactional(readOnly = true)
    public List<WfTaskVO> todoTasks(String role, String keyword) {
        String targetRole = resolveQueryRole(role);
        var tasks = taskMapper.findTodoByRole(targetRole);
        return enrichTasks(tasks, keyword);
    }

    @Transactional(readOnly = true)
    public List<WfTaskVO> doneTasks(String role, String keyword) {
        String targetRole = resolveQueryRole(role);
        var tasks = taskMapper.findDoneByRole(targetRole);
        return enrichTasks(tasks, keyword);
    }

    @Transactional(readOnly = true)
    public List<WfInstanceVO> sentInstances(String initiatorId, String role, String keyword) {
        var user = AuthContext.current();
        String filterInitiator = hasText(initiatorId) ? initiatorId.strip() : null;
        if (isAuthenticated(user) && user.role() != Role.ADMIN) {
            resolveQueryRole(role);
            if (filterInitiator != null && !filterInitiator.equals(user.userId())) {
                throw new BizException(ErrorCode.FORBIDDEN, "仅可查询自己的已发流程");
            }
            filterInitiator = user.userId();
        }
        if (filterInitiator == null) {
            if (hasText(role)) {
                Role parsed = parseRoleEnum(role.strip());
                if (parsed != Role.ADMIN) {
                    filterInitiator = jwtTokenService.findByRole(parsed).userId();
                }
            } else if (user != null && user.role() != Role.ADMIN) {
                filterInitiator = user.userId();
            }
        }
        var wrapper = Wrappers.<WfInstance>lambdaQuery()
                .eq(hasText(filterInitiator), WfInstance::getInitiatorId, filterInitiator)
                .and(hasText(keyword), q -> q.like(WfInstance::getInstanceNo, keyword.strip())
                        .or().like(WfInstance::getBizNo, keyword.strip())
                        .or().like(WfInstance::getTitle, keyword.strip()))
                .orderByDesc(WfInstance::getCreatedAt, WfInstance::getId);
        return instanceMapper.selectList(wrapper).stream().map(WfInstanceVO::from).toList();
    }

    @Transactional(readOnly = true)
    public List<WfCoordinationVO> pendingCoordinations(String role, String keyword) {
        String targetRole = resolveQueryRole(role);
        var list = coordinationMapper.selectList(Wrappers.<WfCoordination>lambdaQuery()
                .eq(WfCoordination::getTargetRole, targetRole)
                .eq(WfCoordination::getStatus, COORD_PENDING)
                .and(hasText(keyword), q -> q.like(WfCoordination::getBizNo, keyword.strip())
                        .or().like(WfCoordination::getTitle, keyword.strip())
                        .or().like(WfCoordination::getRequestComment, keyword.strip()))
                .orderByDesc(WfCoordination::getCreatedAt, WfCoordination::getId));
        return list.stream().map(WfCoordinationVO::from).toList();
    }

    @Transactional(readOnly = true)
    public List<WfCoordinationVO> doneCoordinations(String role, String keyword) {
        String targetRole = resolveQueryRole(role);
        var list = coordinationMapper.selectList(Wrappers.<WfCoordination>lambdaQuery()
                .eq(WfCoordination::getTargetRole, targetRole)
                .eq(WfCoordination::getStatus, COORD_REPLIED)
                .and(hasText(keyword), q -> q.like(WfCoordination::getBizNo, keyword.strip())
                        .or().like(WfCoordination::getTitle, keyword.strip())
                        .or().like(WfCoordination::getFeedbackComment, keyword.strip()))
                .orderByDesc(WfCoordination::getRepliedAt, WfCoordination::getId));
        return list.stream().map(WfCoordinationVO::from).toList();
    }

    @Transactional(readOnly = true)
    public List<WfCcVO> ccList(String role, Boolean unreadOnly) {
        String targetRole = resolveQueryRole(role);
        var list = ccMapper.selectList(Wrappers.<WfCc>lambdaQuery()
                .eq(WfCc::getReceiverRole, targetRole)
                .eq(Boolean.TRUE.equals(unreadOnly), WfCc::getReadFlag, 0)
                .orderByDesc(WfCc::getCreatedAt, WfCc::getId));
        return list.stream().map(WfCcVO::from).toList();
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public WfCcVO markCcRead(long ccId) {
        var cc = Checks.requireFound(ccMapper.selectById(ccId), "抄送记录");
        var user = AuthContext.current();
        if (isAuthenticated(user)
                && user.role() != Role.ADMIN
                && !user.role().name().equals(cc.getReceiverRole())) {
            throw new BizException(ErrorCode.FORBIDDEN, "当前角色无权操作该抄送记录");
        }
        if (!Integer.valueOf(1).equals(cc.getReadFlag())) {
            cc.setReadFlag(1);
            cc.setReadAt(LocalDateTime.now());
            Checks.requireUpdated(ccMapper.updateById(cc));
        }
        return WfCcVO.from(cc);
    }

    /* ==================== 会签办理核心操作 ==================== */

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public WfInstanceDetailVO approveTask(long taskId, ApproveTaskRequest req) {
        var instance = lockInstanceForTask(taskId);
        var task = Checks.requireFound(taskMapper.lockById(taskId), "待办任务");

        ensureTaskActionable(instance, task);
        var actor = verifyAndResolveActor(task.getAssigneeRole());

        LocalDateTime now = LocalDateTime.now();
        String comment = (req != null && hasText(req.comment())) ? truncate(req.comment().strip(), 500) : "同意";

        // 节点可填字段白名单强校验
        Map<String, Object> fieldValues = req != null && req.fieldValues() != null
                ? new LinkedHashMap<>(req.fieldValues()) : new LinkedHashMap<>();
        if (!fieldValues.isEmpty()) {
            validateEditableFields(task, fieldValues);
            normalizeFields(fieldValues);
            checkParallelFields(task, fieldValues);
            task.setFieldPayload(toJson(fieldValues));
            findCallback(instance.getBizType()).ifPresent(cb ->
                    cb.onNodeFieldUpdate(instance.getBizId(), task.getNodeCode(), fieldValues, actor.displayName()));
        }

        task.setStatus(TASK_APPROVED);
        task.setAssigneeUserId(actor.userId());
        task.setAssigneeName(actor.displayName());
        task.setActionComment(comment);
        task.setReadFlag(1);
        task.setHandledAt(now);
        Checks.requireUpdated(taskMapper.updateById(task));

        if (req != null && req.ccRoles() != null && !req.ccRoles().isEmpty()) {
            insertCcRecords(instance, actor.displayName(), req.ccRoles(), now);
        }

        // 判定当前步骤是否完成
        if (MODE_OR_ANY.equals(task.getApprovalMode())) {
            // 同一步骤可同时命中其他节点，或签仅能关闭本节点的候选人。
            cancelOpenTasks(instance.getId(), task.getId(), task.getNodeId(), now);
            cancelOpenCoordinationsForNode(instance.getId(), task.getNodeId(), now);
        }
        boolean stepCompleted = taskMapper.selectCount(Wrappers.<WfTask>lambdaQuery()
                .eq(WfTask::getInstanceId, instance.getId())
                .eq(WfTask::getStepOrder, task.getStepOrder())
                .in(WfTask::getStatus, List.of(TASK_PENDING, TASK_COMMUNICATING))) == 0;

        if (!stepCompleted) {
            recordApproval(instance, ApprovalAction.APPROVE, STATUS_RUNNING, STATUS_RUNNING,
                    actor.displayName(), "[" + task.getNodeName() + "] " + comment, now);
            return buildDetail(instance);
        }

        // 只有步骤汇合后才按本轮核定金额选择后续节点。
        Map<String, Object> aggregatedFields = aggregateApprovedFields(instance.getId());
        if ("PAYMENT_APPLY".equals(instance.getBizType()) && aggregatedFields.get("approvedAmount") != null) {
            instance.setAmount(new BigDecimal(aggregatedFields.get("approvedAmount").toString()));
        } else if ("CONTRACT_CHANGE".equals(instance.getBizType())) {
            instance.setAmount(aggregatedFields.get("assessedAmount") == null ? instance.getInitialAmount()
                    : new BigDecimal(aggregatedFields.get("assessedAmount").toString()));
        }
        // 查找下一个命中的步骤
        var matchedByStep = matchedNodesByStep(instanceNodes(instance), instance.getAmount());
        Integer nextStep = matchedByStep.higherKey(task.getStepOrder());
        if (nextStep != null) {
            List<WfNode> nextNodes = matchedByStep.get(nextStep);
            validateStepHasRoles(nextNodes);
            createTasksForStep(instance, nextNodes, now);
            instance.setCurrentStep(nextStep);
            instance.setCurrentNodeName(joinNodeNames(nextNodes));
            instance.setUpdatedAt(null);
            Checks.requireUpdated(instanceMapper.updateById(instance));
            recordApproval(instance, ApprovalAction.APPROVE, STATUS_RUNNING, STATUS_RUNNING,
                    actor.displayName(), "[" + task.getNodeName() + "] " + comment + " -> 进入" + instance.getCurrentNodeName(), now);
            return buildDetail(instance);
        }

        // 全部节点完成：流程终审通过
        instance.setStatus(STATUS_APPROVED);
        instance.setFinishedAt(now);
        if ("CONTRACT_CHANGE".equals(instance.getBizType()) && aggregatedFields.get("needAuditConfirm") != null) {
            instance.setNeedAuditPush(Integer.parseInt(aggregatedFields.get("needAuditConfirm").toString()));
        }
        if (Integer.valueOf(1).equals(instance.getNeedAuditPush())) {
            enqueueAuditPush(instance, actor.displayName(), now);
            instance.setAuditPushStatus("PENDING");
        }
        instance.setUpdatedAt(null);
        Checks.requireUpdated(instanceMapper.updateById(instance));

        recordApproval(instance, ApprovalAction.APPROVE, STATUS_RUNNING, STATUS_APPROVED,
                actor.displayName(), "[" + task.getNodeName() + "] " + comment, now);

        findCallback(instance.getBizType()).ifPresent(cb ->
                cb.onApproved(instance.getBizId(), actor.displayName(), comment, aggregatedFields));

        return buildDetail(instance);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public WfInstanceDetailVO rejectTask(long taskId, RejectTaskRequest req) {
        var instance = lockInstanceForTask(taskId);
        var task = Checks.requireFound(taskMapper.lockById(taskId), "待办任务");

        ensureTaskActionable(instance, task);
        var actor = verifyAndResolveActor(task.getAssigneeRole());

        LocalDateTime now = LocalDateTime.now();
        String comment = (req != null && hasText(req.comment())) ? truncate(req.comment().strip(), 500) : "驳回";

        task.setStatus(TASK_REJECTED);
        task.setAssigneeUserId(actor.userId());
        task.setAssigneeName(actor.displayName());
        task.setActionComment(comment);
        task.setReadFlag(1);
        task.setHandledAt(now);
        Checks.requireUpdated(taskMapper.updateById(task));

        // 一票否决：取消同实例其余全部未办任务与未反馈沟通
        cancelOpenTasks(instance.getId(), task.getId(), null, now);
        cancelOpenCoordinations(instance.getId(), now);

        instance.setStatus(STATUS_REJECTED);
        instance.setFinishedAt(now);
        instance.setUpdatedAt(null);
        Checks.requireUpdated(instanceMapper.updateById(instance));

        recordApproval(instance, ApprovalAction.REJECT, STATUS_RUNNING, STATUS_REJECTED,
                actor.displayName(), "[" + task.getNodeName() + "] " + comment, now);

        findCallback(instance.getBizType()).ifPresent(cb ->
                cb.onRejected(instance.getBizId(), actor.displayName(), comment));

        return buildDetail(instance);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public WfInstanceDetailVO returnTask(long taskId, ReturnTaskRequest req) {
        if (req == null || !hasText(req.returnTarget())) {
            throw new BizException(ErrorCode.INVALID_ARGUMENT, "请指定退回目标（PREVIOUS 或 INITIATOR）");
        }
        String target = req.returnTarget().strip().toUpperCase(Locale.ROOT);
        if (!"PREVIOUS".equals(target) && !"INITIATOR".equals(target)) {
            throw new BizException(ErrorCode.INVALID_ARGUMENT, "退回目标仅支持 PREVIOUS 或 INITIATOR");
        }

        var instance = lockInstanceForTask(taskId);
        var task = Checks.requireFound(taskMapper.lockById(taskId), "待办任务");

        ensureTaskActionable(instance, task);
        var node = taskNode(instance, task);
        if (Integer.valueOf(0).equals(node.getAllowReturn())) {
            throw new BizException(ErrorCode.INVALID_STATE, "当前节点配置不允许退回");
        }
        var actor = verifyAndResolveActor(task.getAssigneeRole());

        LocalDateTime now = LocalDateTime.now();
        String comment = hasText(req.comment()) ? truncate(req.comment().strip(), 500) : "退回补充资料";

        task.setStatus(TASK_RETURNED);
        task.setAssigneeUserId(actor.userId());
        task.setAssigneeName(actor.displayName());
        task.setActionComment(comment);
        task.setReadFlag(1);
        task.setHandledAt(now);
        Checks.requireUpdated(taskMapper.updateById(task));

        cancelOpenTasks(instance.getId(), task.getId(), null, now);
        cancelOpenCoordinations(instance.getId(), now);

        if ("PREVIOUS".equals(target)) {
            var matchedByStep = matchedNodesByStep(instanceNodes(instance), instance.getAmount());
            Integer prevStep = matchedByStep.lowerKey(task.getStepOrder());
            if (prevStep == null) {
                throw new BizException(ErrorCode.INVALID_STATE, "当前已是首节点，无法退回上一节点，请退回发起人");
            }
            List<WfNode> prevNodes = matchedByStep.get(prevStep);
            validateStepHasRoles(prevNodes);
            createTasksForStep(instance, prevNodes, now);

            instance.setCurrentStep(prevStep);
            instance.setCurrentNodeName(joinNodeNames(prevNodes));
            instance.setUpdatedAt(null);
            Checks.requireUpdated(instanceMapper.updateById(instance));

            recordApproval(instance, ApprovalAction.RETURN, STATUS_RUNNING, STATUS_RUNNING,
                    actor.displayName(), "[退回上一节点:" + instance.getCurrentNodeName() + "] " + comment, now);

            findCallback(instance.getBizType()).ifPresent(cb ->
                    cb.onReturnedToPrevious(instance.getBizId(), actor.displayName(), comment,
                            aggregateApprovedFields(instance.getId())));
        } else {
            instance.setStatus(STATUS_RETURNED);
            instance.setFinishedAt(now);
            instance.setUpdatedAt(null);
            Checks.requireUpdated(instanceMapper.updateById(instance));

            recordApproval(instance, ApprovalAction.RETURN, STATUS_RUNNING, STATUS_RETURNED,
                    actor.displayName(), "[退回发起人] " + comment, now);

            findCallback(instance.getBizType()).ifPresent(cb ->
                    cb.onReturnedToInitiator(instance.getBizId(), actor.displayName(), comment));
        }

        return buildDetail(instance);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public WfInstanceDetailVO communicate(long taskId, CommunicateTaskRequest req) {
        if (req == null || req.targetRoles() == null || req.targetRoles().isEmpty() || !hasText(req.comment())) {
            throw new BizException(ErrorCode.INVALID_ARGUMENT, "请指定沟通对象和征询说明");
        }

        var instance = lockInstanceForTask(taskId);
        var task = Checks.requireFound(taskMapper.lockById(taskId), "待办任务");

        if (!STATUS_RUNNING.equals(instance.getStatus())) {
            throw new BizException(ErrorCode.INVALID_STATE, "当前流程实例已结束，无法发起沟通");
        }
        if (!TASK_PENDING.equals(task.getStatus()) && !TASK_COMMUNICATING.equals(task.getStatus())) {
            throw new BizException(ErrorCode.INVALID_STATE, "当前待办状态不允许发起沟通");
        }
        var node = taskNode(instance, task);
        if (Integer.valueOf(0).equals(node.getAllowCoordination())) {
            throw new BizException(ErrorCode.INVALID_STATE, "当前节点不允许发起临时沟通");
        }

        var actor = verifyAndResolveActor(task.getAssigneeRole());
        Set<String> targetRoles = new LinkedHashSet<>();
        for (String r : req.targetRoles()) {
            if (hasText(r)) {
                targetRoles.add(parseRoleEnum(r.strip()).name());
            }
        }
        if (targetRoles.isEmpty()) {
            throw new BizException(ErrorCode.INVALID_ARGUMENT, "至少需要指定一个有效的沟通角色");
        }

        LocalDateTime now = LocalDateTime.now();
        String reqComment = truncate(req.comment().strip(), 500);

        String prevTaskStatus = task.getStatus();
        task.setStatus(TASK_COMMUNICATING);
        task.setReadFlag(1);
        Checks.requireUpdated(taskMapper.updateById(task));

        for (String roleName : targetRoles) {
            var targetAccount = findAccountByRole(roleName);
            var coord = new WfCoordination();
            coord.setInstanceId(instance.getId());
            coord.setParentTaskId(task.getId());
            coord.setBizNo(instance.getBizNo());
            coord.setTitle(instance.getTitle());
            coord.setRequesterUserId(actor.userId());
            coord.setRequesterName(actor.displayName());
            coord.setTargetRole(roleName);
            coord.setTargetUserId(targetAccount != null ? targetAccount.userId() : null);
            coord.setTargetName(targetAccount != null ? targetAccount.displayName() : null);
            coord.setRequestComment(reqComment);
            coord.setStatus(COORD_PENDING);
            coord.setCreatedAt(now);
            coordinationMapper.insert(coord);
        }

        recordApproval(instance, ApprovalAction.COMMUNICATE, prevTaskStatus, TASK_COMMUNICATING,
                actor.displayName(), "[发起临时沟通->" + String.join(",", targetRoles) + "] " + reqComment, now);

        return buildDetail(instance);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public WfCoordinationVO replyCoordination(long coordId, ReplyCoordinationRequest req) {
        if (req == null || !hasText(req.feedbackComment())) {
            throw new BizException(ErrorCode.INVALID_ARGUMENT, "反馈意见不能为空");
        }
        var snapshot = Checks.requireFound(coordinationMapper.selectById(coordId), "沟通协办记录");
        var instance = Checks.requireFound(instanceMapper.lockById(snapshot.getInstanceId()), "流程实例");
        var task = Checks.requireFound(taskMapper.lockById(snapshot.getParentTaskId()), "主待办任务");
        var coord = Checks.requireFound(coordinationMapper.lockById(coordId), "沟通协办记录");

        if (!STATUS_RUNNING.equals(instance.getStatus()) || !TASK_COMMUNICATING.equals(task.getStatus())
                || !task.getInstanceId().equals(instance.getId()) || !COORD_PENDING.equals(coord.getStatus())) {
            throw new BizException(ErrorCode.INVALID_STATE, "该沟通协办已处理，无需重复反馈");
        }
        var actor = verifyAndResolveActor(coord.getTargetRole());

        LocalDateTime now = LocalDateTime.now();
        String feedback = truncate(req.feedbackComment().strip(), 500);

        coord.setStatus(COORD_REPLIED);
        coord.setFeedbackComment(feedback);
        coord.setTargetUserId(actor.userId());
        coord.setTargetName(actor.displayName());
        coord.setRepliedAt(now);
        Checks.requireUpdated(coordinationMapper.updateById(coord));

        long pendingCount = coordinationMapper.selectCount(Wrappers.<WfCoordination>lambdaQuery()
                .eq(WfCoordination::getParentTaskId, task.getId())
                .eq(WfCoordination::getStatus, COORD_PENDING));

        String toStatus = task.getStatus();
        if (pendingCount == 0 && TASK_COMMUNICATING.equals(task.getStatus())
                && STATUS_RUNNING.equals(instance.getStatus())) {
            task.setStatus(TASK_PENDING);
            Checks.requireUpdated(taskMapper.updateById(task));
            toStatus = TASK_PENDING;
        }

        recordApproval(instance, ApprovalAction.FEEDBACK, TASK_COMMUNICATING, toStatus,
                actor.displayName(), "[沟通反馈] " + feedback, now);

        return WfCoordinationVO.from(coord);
    }

    /* ==================== 管理员监控干预与审计推送 ==================== */

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public WfInstanceDetailVO voidInstance(long instanceId, VoidInstanceRequest req) {
        requireAdminIfAuthenticated();
        var instance = Checks.requireFound(instanceMapper.lockById(instanceId), "流程实例");
        if (!STATUS_RUNNING.equals(instance.getStatus())) {
            throw new BizException(ErrorCode.INVALID_STATE, "仅运行中的流程实例允许强制作废");
        }
        LocalDateTime now = LocalDateTime.now();
        String operator = Checks.operator("管理员");
        String comment = (req != null && hasText(req.comment()))
                ? truncate(req.comment().strip(), 500) : "管理员强制作废流程";

        cancelOpenTasks(instance.getId(), null, null, now);
        cancelOpenCoordinations(instance.getId(), now);

        instance.setStatus(STATUS_VOIDED);
        instance.setFinishedAt(now);
        instance.setUpdatedAt(null);
        Checks.requireUpdated(instanceMapper.updateById(instance));

        recordApproval(instance, ApprovalAction.VOID, STATUS_RUNNING, STATUS_VOIDED, operator, comment, now);

        findCallback(instance.getBizType()).ifPresent(cb ->
                cb.onReturnedToInitiator(instance.getBizId(), operator, comment));

        return buildDetail(instance);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public WfInstanceDetailVO reassignTask(long instanceId, ReassignTaskRequest req) {
        requireAdminIfAuthenticated();
        if (req == null || req.taskId() == null || !hasText(req.targetRole())) {
            throw new BizException(ErrorCode.INVALID_ARGUMENT, "请指定待办任务与目标办理角色");
        }
        Role targetRole = parseRoleEnum(req.targetRole().strip());

        var instance = lockInstanceForTask(req.taskId());
        if (instance.getId() != instanceId) {
            throw new BizException(ErrorCode.INVALID_ARGUMENT, "任务与流程实例不匹配");
        }
        var task = Checks.requireFound(taskMapper.lockById(req.taskId()), "待办任务");
        if (!Objects.equals(task.getInstanceId(), instance.getId())) {
            throw new BizException(ErrorCode.INVALID_ARGUMENT, "任务与流程实例不匹配");
        }
        if (!STATUS_RUNNING.equals(instance.getStatus())
                || (!TASK_PENDING.equals(task.getStatus()) && !TASK_COMMUNICATING.equals(task.getStatus()))) {
            throw new BizException(ErrorCode.INVALID_STATE, "仅未办结的任务允许转办");
        }

        if (currentRound(instance.getId(), task.getStepOrder()).stream().anyMatch(t ->
                !t.getId().equals(task.getId()) && targetRole.name().equals(t.getAssigneeRole()))) {
            throw new BizException(ErrorCode.INVALID_STATE, "该角色已参与本轮会签，不能重复转办");
        }
        String oldRole = task.getAssigneeRole();
        var targetAccount = jwtTokenService.findByRole(targetRole);
        task.setAssigneeRole(targetRole.name());
        task.setAssigneeUserId(targetAccount.userId());
        task.setAssigneeName(targetAccount.displayName());
        Checks.requireUpdated(taskMapper.updateById(task));

        String operator = Checks.operator("管理员");
        String note = hasText(req.comment()) ? req.comment().strip() : "管理员调整办理角色";
        recordApproval(instance, ApprovalAction.SUBMIT, task.getStatus(), task.getStatus(), operator,
                truncate("[转办:" + oldRole + "->" + targetRole.name() + "] " + note, 500), LocalDateTime.now());

        return buildDetail(instance);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public WfInstanceVO pushAudit(long instanceId) {
        var instance = Checks.requireFound(instanceMapper.lockById(instanceId), "流程实例");
        LocalDateTime now = LocalDateTime.now();
        String operator = Checks.operator("系统");
        requireVisible(instanceId);
        if (!STATUS_APPROVED.equals(instance.getStatus())) {
            throw new BizException(ErrorCode.INVALID_STATE, "仅审批通过的流程允许推送审计");
        }
        enqueueAuditPush(instance, operator, now);
        instance.setNeedAuditPush(1);
        instance.setAuditPushStatus("PENDING");
        instance.setUpdatedAt(null);
        Checks.requireUpdated(instanceMapper.updateById(instance));
        return WfInstanceVO.from(instance);
    }

    /* ==================== 内部辅助方法 ==================== */

    // 同实例驳回、退回、或签和作废均会取消兄弟任务，必须先锁实例，再锁任务、沟通和业务行。
    private WfInstance lockInstanceForTask(long taskId) {
        var snapshot = Checks.requireFound(taskMapper.selectById(taskId), "待办任务");
        return Checks.requireFound(instanceMapper.lockById(snapshot.getInstanceId()), "流程实例");
    }

    private void restrictVisibility(LambdaQueryWrapper<WfInstance> query) {
        var user = AuthContext.current();
        if (!isAuthenticated(user) || user.role() == Role.ADMIN) return;
        query.and(q -> q.eq(WfInstance::getInitiatorId, user.userId())
                .or().apply("EXISTS (SELECT 1 FROM wf_task t WHERE t.instance_id = wf_instance.id AND t.assignee_role = {0})", user.role().name())
                .or().apply("EXISTS (SELECT 1 FROM wf_coordination c WHERE c.instance_id = wf_instance.id AND c.target_role = {0})", user.role().name())
                .or().apply("EXISTS (SELECT 1 FROM wf_cc r WHERE r.instance_id = wf_instance.id AND r.receiver_role = {0})", user.role().name()));
    }

    private void requireVisible(long instanceId) {
        var query = Wrappers.<WfInstance>lambdaQuery().eq(WfInstance::getId, instanceId);
        restrictVisibility(query);
        if (instanceMapper.selectCount(query) == 0) {
            throw new BizException(ErrorCode.FORBIDDEN, "仅发起人、流程参与者及管理员可查看此流程");
        }
    }

    private WfInstanceDetailVO buildDetail(WfInstance instance) {
        var matchedMap = matchedNodesByStep(instanceNodes(instance), instance.getAmount());
        List<WfNode> nodes = matchedMap.values().stream().flatMap(Collection::stream).toList();
        var tasks = taskMapper.findByInstanceId(instance.getId()).stream()
                .map(t -> WfTaskVO.from(t, instance))
                .toList();
        var coords = coordinationMapper.selectList(Wrappers.<WfCoordination>lambdaQuery()
                        .eq(WfCoordination::getInstanceId, instance.getId())
                        .orderByAsc(WfCoordination::getCreatedAt, WfCoordination::getId))
                .stream().map(WfCoordinationVO::from).toList();
        var ccs = ccMapper.selectList(Wrappers.<WfCc>lambdaQuery()
                        .eq(WfCc::getInstanceId, instance.getId())
                        .orderByAsc(WfCc::getCreatedAt, WfCc::getId))
                .stream().map(WfCcVO::from).toList();
        return new WfInstanceDetailVO(
                WfInstanceVO.from(instance),
                nodes.stream().map(WfNodeVO::from).toList(),
                tasks,
                coords,
                ccs
        );
    }

    private List<WfTaskVO> enrichTasks(List<WfTask> tasks, String keyword) {
        if (tasks.isEmpty()) {
            return List.of();
        }
        Set<Long> instanceIds = tasks.stream().map(WfTask::getInstanceId).collect(Collectors.toSet());
        Map<Long, WfInstance> instMap = instanceMapper.selectByIds(instanceIds).stream()
                .collect(Collectors.toMap(WfInstance::getId, Function.identity()));
        String kw = hasText(keyword) ? keyword.strip().toLowerCase(Locale.ROOT) : null;
        return tasks.stream()
                .map(t -> WfTaskVO.from(t, instMap.get(t.getInstanceId())))
                .filter(vo -> kw == null
                        || containsIgnoreCase(vo.bizNo(), kw)
                        || containsIgnoreCase(vo.title(), kw)
                        || containsIgnoreCase(vo.nodeName(), kw)
                        || containsIgnoreCase(vo.instanceNo(), kw))
                .toList();
    }

    private List<WfNode> templateNodes(long definitionId) {
        return nodeMapper.selectList(Wrappers.<WfNode>lambdaQuery()
                .eq(WfNode::getDefinitionId, definitionId)
                .orderByAsc(WfNode::getStepOrder, WfNode::getId));
    }

    private List<WfNode> instanceNodes(WfInstance instance) {
        if (!hasText(instance.getNodeSnapshot())) return templateNodes(instance.getDefinitionId());
        try {
            return objectMapper.readValue(instance.getNodeSnapshot(), new TypeReference<List<WfNode>>() {});
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("无法读取会签节点快照", ex);
        }
    }

    private WfNode taskNode(WfInstance instance, WfTask task) {
        return Checks.requireFound(instanceNodes(instance).stream()
                .filter(n -> n.getId().equals(task.getNodeId())).findFirst().orElse(null), "流程节点");
    }

    private TreeMap<Integer, List<WfNode>> matchedNodesByStep(List<WfNode> allNodes, BigDecimal amount) {
        BigDecimal compareAmount = amount == null ? BigDecimal.ZERO : amount.abs();
        var grouped = new TreeMap<Integer, List<WfNode>>();
        for (var node : allNodes) {
            boolean minOk = node.getMinAmount() == null || compareAmount.compareTo(node.getMinAmount()) >= 0;
            boolean maxOk = node.getMaxAmount() == null || compareAmount.compareTo(node.getMaxAmount()) < 0;
            if (minOk && maxOk) {
                grouped.computeIfAbsent(node.getStepOrder(), k -> new ArrayList<>()).add(node);
            }
        }
        return grouped;
    }

    private void validateStepHasRoles(List<WfNode> nodes) {
        if (nodes == null || nodes.isEmpty()) {
            throw new BizException(ErrorCode.INVALID_STATE, "步骤未配置审批节点，禁止自动通过");
        }
        int totalRoles = 0;
        for (var node : nodes) {
            var roles = parseRoles(node.getAssigneeRoles());
            if (roles.isEmpty()) {
                throw new BizException(ErrorCode.INVALID_STATE, "节点[" + node.getNodeName() + "]未配置审批角色，禁止自动通过");
            }
            totalRoles += roles.size();
        }
        if (totalRoles == 0) {
            throw new BizException(ErrorCode.INVALID_STATE, "当前步骤无匹配办理角色，禁止自动通过");
        }
    }

    private void createTasksForStep(WfInstance instance, List<WfNode> nodes, LocalDateTime now) {
        for (var node : nodes) {
            List<String> roles = parseRoles(node.getAssigneeRoles());
            for (String roleName : roles) {
                var account = findAccountByRole(roleName);
                var task = new WfTask();
                task.setInstanceId(instance.getId());
                task.setNodeId(node.getId());
                task.setStepOrder(node.getStepOrder());
                task.setNodeCode(node.getNodeCode());
                task.setNodeName(node.getNodeName());
                task.setApprovalMode(node.getApprovalMode());
                task.setAssigneeRole(roleName);
                task.setAssigneeUserId(account != null ? account.userId() : null);
                task.setAssigneeName(account != null ? account.displayName() : null);
                task.setStatus(TASK_PENDING);
                task.setEditableFields(node.getEditableFields());
                task.setReadFlag(0);
                task.setVersion(0);
                task.setCreatedAt(now);
                taskMapper.insert(task);
            }
        }
    }

    private void insertCcRecords(WfInstance instance, String senderName, List<String> ccRoles, LocalDateTime now) {
        if (ccRoles == null || ccRoles.isEmpty()) {
            return;
        }
        Set<String> uniqueRoles = new LinkedHashSet<>();
        for (String role : ccRoles) {
            if (hasText(role)) {
                uniqueRoles.add(parseRoleEnum(role).name());
            }
        }
        for (String roleName : uniqueRoles) {
            var account = findAccountByRole(roleName);
            var cc = new WfCc();
            cc.setInstanceId(instance.getId());
            cc.setBizType(instance.getBizType());
            cc.setBizNo(instance.getBizNo());
            cc.setTitle(instance.getTitle());
            cc.setSenderName(truncate(senderName, 64));
            cc.setReceiverRole(roleName);
            cc.setReceiverUserId(account != null ? account.userId() : null);
            cc.setReceiverName(account != null ? account.displayName() : null);
            cc.setReadFlag(0);
            cc.setCreatedAt(now);
            ccMapper.insert(cc);
        }
    }

    private void ensureTaskActionable(WfInstance instance, WfTask task) {
        if (!STATUS_RUNNING.equals(instance.getStatus())) {
            throw new BizException(ErrorCode.INVALID_STATE, "流程实例已结束，当前状态：" + instance.getStatus());
        }
        if (!instance.getCurrentStep().equals(task.getStepOrder())) {
            throw new BizException(ErrorCode.INVALID_STATE, "当前流程已离开此节点");
        }
        if (TASK_COMMUNICATING.equals(task.getStatus())) {
            throw new BizException(ErrorCode.INVALID_STATE, "尚有未反馈的沟通任务，请等待协办反馈后再审批");
        }
        if (!TASK_PENDING.equals(task.getStatus())) {
            throw new BizException(ErrorCode.INVALID_STATE, "当前待办任务已处理，状态：" + task.getStatus());
        }
    }

    private AuthUserVO verifyAndResolveActor(String expectedRole) {
        var user = AuthContext.current();
        if (isAuthenticated(user)) {
            if (!user.role().name().equals(expectedRole)) {
                throw new BizException(ErrorCode.FORBIDDEN,
                        "当前角色(" + user.role().getLabel() + ")无权办理[" + expectedRole + "]节点任务");
            }
            return user;
        }
        // 未携带 JWT 的兼容演示模式：按任务目标角色解析演示账号留痕
        var account = findAccountByRole(expectedRole);
        if (account != null) {
            return account;
        }
        return user != null ? user : new AuthUserVO("1001", "admin", "系统演示", Role.ADMIN, "基建与后勤处", null);
    }

    private void requireAdminIfAuthenticated() {
        var user = AuthContext.current();
        if (isAuthenticated(user) && user.role() != Role.ADMIN) {
            throw new BizException(ErrorCode.FORBIDDEN, "仅管理员（ADMIN）可执行此操作");
        }
    }

    private boolean isAuthenticated(AuthUserVO user) {
        return user != null && hasText(user.token());
    }

    private void validateEditableFields(WfTask task, Map<String, Object> fieldValues) {
        Set<String> allowed = new HashSet<>();
        if (hasText(task.getEditableFields())) {
            for (String f : task.getEditableFields().split(",")) {
                if (hasText(f)) {
                    allowed.add(f.strip());
                }
            }
        }
        for (String key : fieldValues.keySet()) {
            if (!allowed.contains(key)) {
                throw new BizException(ErrorCode.FORBIDDEN,
                        "当前节点[" + task.getNodeName() + "]无权修改字段：" + key);
            }
        }
    }

    private void normalizeFields(Map<String, Object> fields) {
        fields.values().removeIf(v -> v == null || v instanceof String s && s.isBlank());
        fields.replaceAll((key, raw) -> {
            String value = raw.toString().strip();
            try {
                return switch (key) {
                    case "approvedAmount", "assessedAmount", "prelimAmount", "retentionRate" -> {
                        if (value.length() > 32) throw new IllegalArgumentException();
                        BigDecimal amount = new BigDecimal(value);
                        boolean rate = key.equals("retentionRate");
                        if (amount.scale() > 2 || amount.scale() < -16 || amount.precision() - amount.scale() > 16
                                || amount.signum() < 0 || (!rate && amount.signum() == 0)
                                || (rate && amount.compareTo(BigDecimal.valueOf(100)) > 0)) {
                            throw new IllegalArgumentException();
                        }
                        yield amount.setScale(2);
                    }
                    case "retentionDueDate" -> LocalDate.parse(value).toString();
                    case "needAuditConfirm" -> switch (value.toLowerCase(Locale.ROOT)) {
                        case "true", "1" -> 1;
                        case "false", "0" -> 0;
                        default -> throw new IllegalArgumentException();
                    };
                    default -> {
                        if (!(raw instanceof String) || value.length() > ("fundSource".equals(key) ? 32 : 500)) {
                            throw new IllegalArgumentException();
                        }
                        yield value;
                    }
                };
            } catch (IllegalArgumentException | DateTimeParseException ex) {
                throw new BizException(ErrorCode.INVALID_ARGUMENT, "请检查会签字段的格式、范围和小数位：" + key);
            }
        });
    }

    // 任务按生成顺序回放，退回会重新生成较小步骤。本轮连同后续旧步骤一起失效，历史意见仍可打印。
    private Map<Integer, List<WfTask>> latestRounds(long instanceId) {
        var rounds = new TreeMap<Integer, List<WfTask>>();
        for (var t : taskMapper.selectList(Wrappers.<WfTask>lambdaQuery()
                .eq(WfTask::getInstanceId, instanceId).orderByAsc(WfTask::getId))) {
            int step = t.getStepOrder();
            if (!rounds.isEmpty() && step < rounds.lastKey()) rounds.tailMap(step).clear();
            rounds.computeIfAbsent(step, ignored -> new ArrayList<>()).add(t);
        }
        return rounds;
    }

    private List<WfTask> currentRound(long instanceId, int step) {
        return latestRounds(instanceId).getOrDefault(step, List.of());
    }

    private Map<String, Object> approvedFields(WfTask task) {
        if (!TASK_APPROVED.equals(task.getStatus()) || !hasText(task.getFieldPayload())) return Map.of();
        try {
            return objectMapper.readerFor(MAP_TYPE)
                    .with(com.fasterxml.jackson.databind.DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
                    .readValue(task.getFieldPayload());
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("无法解析节点提交的业务字段 JSON", e);
        }
    }

    private void checkParallelFields(WfTask task, Map<String, Object> incoming) {
        for (var peer : currentRound(task.getInstanceId(), task.getStepOrder())) {
            approvedFields(peer).forEach((key, previous) -> {
                if (!incoming.containsKey(key)) return;
                var value = incoming.get(key);
                boolean same = value instanceof BigDecimal amount && previous instanceof Number number
                        ? amount.compareTo(new BigDecimal(number.toString())) == 0 : Objects.equals(value, previous);
                if (!same) {
                    throw new BizException(ErrorCode.INVALID_STATE, "与本轮其他会签人的填写结果不一致，请核对或退回：" + key);
                }
            });
        }
    }

    private Map<String, Object> aggregateApprovedFields(long instanceId) {
        Map<String, Object> merged = new LinkedHashMap<>();
        latestRounds(instanceId).values().forEach(tasks -> tasks.forEach(t -> merged.putAll(approvedFields(t))));
        return merged;
    }

    private void cancelOpenTasks(long instanceId, Long excludeTaskId, Long nodeId, LocalDateTime now) {
        taskMapper.update(null, Wrappers.<WfTask>lambdaUpdate()
                .eq(WfTask::getInstanceId, instanceId)
                .ne(excludeTaskId != null, WfTask::getId, excludeTaskId)
                .eq(nodeId != null, WfTask::getNodeId, nodeId)
                .in(WfTask::getStatus, List.of(TASK_PENDING, TASK_COMMUNICATING))
                .set(WfTask::getStatus, TASK_CANCELED)
                .set(WfTask::getHandledAt, now));
    }

    private void cancelOpenCoordinations(long instanceId, LocalDateTime now) {
        coordinationMapper.update(null, Wrappers.<WfCoordination>lambdaUpdate()
                .eq(WfCoordination::getInstanceId, instanceId)
                .eq(WfCoordination::getStatus, COORD_PENDING)
                .set(WfCoordination::getStatus, COORD_CANCELED)
                .set(WfCoordination::getRepliedAt, now));
    }

    private void cancelOpenCoordinationsForNode(long instanceId, long nodeId, LocalDateTime now) {
        var stepTaskIds = taskMapper.selectList(Wrappers.<WfTask>lambdaQuery()
                        .eq(WfTask::getInstanceId, instanceId)
                        .eq(WfTask::getNodeId, nodeId))
                .stream().map(WfTask::getId).toList();
        if (stepTaskIds.isEmpty()) {
            return;
        }
        coordinationMapper.update(null, Wrappers.<WfCoordination>lambdaUpdate()
                .in(WfCoordination::getParentTaskId, stepTaskIds)
                .eq(WfCoordination::getStatus, COORD_PENDING)
                .set(WfCoordination::getStatus, COORD_CANCELED)
                .set(WfCoordination::getRepliedAt, now));
    }

    private void recordApproval(WfInstance instance, ApprovalAction action, String fromStatus,
                                String toStatus, String operator, String comment, LocalDateTime now) {
        var record = new ApprovalRecord();
        record.setBizType(truncate(instance.getBizType(), 30));
        record.setBizId(instance.getBizId());
        record.setBizNo(truncate(instance.getBizNo(), 32));
        record.setAction(action);
        record.setFromStatus(truncate(fromStatus, 20));
        record.setToStatus(truncate(toStatus, 20));
        record.setOperator(truncate(operator, 64));
        record.setComment(truncate(comment, 500));
        record.setCreatedAt(now);
        approvalRecordMapper.insert(record);
    }

    private void enqueueAuditPush(WfInstance instance, String operator, LocalDateTime now) {
        var event = new OutboxEvent();
        event.setEventId("evt-audit-" + UUID.randomUUID());
        event.setAggregateType(truncate(instance.getBizType(), 40));
        event.setAggregateId(String.valueOf(instance.getBizId()));
        event.setEventType("AUDIT_PUSH");
        event.setStatus(OutboxStatus.NEW);
        event.setRetryCount(0);
        event.setNextRetryAt(now.withNano(0));
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("instanceId", instance.getId());
        payload.put("instanceNo", instance.getInstanceNo());
        payload.put("bizType", instance.getBizType());
        payload.put("bizId", instance.getBizId());
        payload.put("bizNo", instance.getBizNo());
        payload.put("title", instance.getTitle());
        payload.put("amount", instance.getAmount());
        payload.put("operator", operator);
        payload.put("pushedAt", now.toString());
        event.setPayload(toJson(payload));
        outboxEventMapper.insert(event);
    }

    private Optional<WorkflowBizCallback> findCallback(String bizType) {
        if (callbacks == null || !hasText(bizType)) {
            return Optional.empty();
        }
        return callbacks.stream()
                .filter(cb -> bizType.equals(cb.supportedBizType()))
                .findFirst();
    }

    private String resolveQueryRole(String role) {
        var user = AuthContext.current();
        if (hasText(role)) {
            Role target = parseRoleEnum(role);
            if (isAuthenticated(user) && user.role() != Role.ADMIN && user.role() != target) {
                throw new BizException(ErrorCode.FORBIDDEN, "仅可查询当前角色的任务");
            }
            return target.name();
        }
        return user != null ? user.role().name() : Role.ADMIN.name();
    }

    private AuthUserVO findAccountByRole(String roleName) {
        try {
            return jwtTokenService.findByRole(Role.valueOf(roleName));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private Role parseRoleEnum(String role) {
        try {
            return Role.valueOf(role.strip().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new BizException(ErrorCode.INVALID_ARGUMENT, "无效的角色编码：" + role);
        }
    }

    private String normalizeRoles(String raw) {
        List<String> normalized = new ArrayList<>();
        for (String token : raw.split(",")) {
            if (hasText(token)) {
                normalized.add(parseRoleEnum(token).name());
            }
        }
        return String.join(",", new LinkedHashSet<>(normalized));
    }

    private List<String> parseRoles(String raw) {
        if (!hasText(raw)) {
            return List.of();
        }
        Set<String> result = new LinkedHashSet<>();
        for (String token : raw.split(",")) {
            if (hasText(token)) {
                result.add(token.strip().toUpperCase(Locale.ROOT));
            }
        }
        return new ArrayList<>(result);
    }

    private String joinNodeNames(List<WfNode> nodes) {
        return truncate(nodes.stream().map(WfNode::getNodeName).collect(Collectors.joining(" / ")), 80);
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("JSON 序列化失败", e);
        }
    }

    private static boolean containsIgnoreCase(String value, String lowerKeyword) {
        return value != null && value.toLowerCase(Locale.ROOT).contains(lowerKeyword);
    }

    private static String truncate(String value, int maxLen) {
        if (value == null || value.length() <= maxLen) {
            return value;
        }
        return value.substring(0, maxLen);
    }
}
