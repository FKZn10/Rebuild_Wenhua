package com.fundguard.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fundguard.cache.FundCachePort;
import com.fundguard.common.auth.AuthContext;
import com.fundguard.common.exception.BizException;
import com.fundguard.common.exception.ErrorCode;
import com.fundguard.domain.dto.Requests.ApproveSettlement;
import com.fundguard.domain.dto.Requests.CreateSettlement;
import com.fundguard.domain.dto.Requests.PushSettlementAudit;
import com.fundguard.domain.entity.OutboxEvent;
import com.fundguard.domain.entity.ProjectSettlement;
import com.fundguard.domain.enums.ContractStatus;
import com.fundguard.domain.enums.OutboxStatus;
import com.fundguard.domain.vo.ProjectSettlementVO;
import com.fundguard.mapper.ContractInfoMapper;
import com.fundguard.mapper.OutboxEventMapper;
import com.fundguard.mapper.ProjectSettlementMapper;
import com.fundguard.workflow.port.WorkflowEnginePort;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static com.fundguard.service.BusinessNumbers.Kind.SETTLEMENT;
import static org.springframework.util.StringUtils.hasText;

@Service
@RequiredArgsConstructor
@Transactional(isolation = Isolation.READ_COMMITTED)
public class SettlementService {
    private static final BigDecimal ZERO = BigDecimal.ZERO.setScale(2);
    private static final BigDecimal DEFAULT_RETENTION_RATE = new BigDecimal("3.00");

    private final ProjectSettlementMapper settlements;
    private final ContractInfoMapper contracts;
    private final OutboxEventMapper events;
    private final BusinessNumbers numbers;
    private final FundCachePort cache;
    private final JdbcTemplate jdbc;
    private final ObjectMapper json;
    private final ObjectProvider<WorkflowEnginePort> workflowPort;
    private final WorkflowPolicy workflowPolicy;

    @Transactional(readOnly = true)
    public List<ProjectSettlementVO> list(Integer year, Long projectId, Long contractId, String status, String keyword) {
        var filter = Wrappers.<ProjectSettlement>query()
                .ge(year != null, "s.created_at", year == null ? null : LocalDateTime.of(year, 1, 1, 0, 0))
                .lt(year != null, "s.created_at", year == null ? null : LocalDateTime.of(year + 1, 1, 1, 0, 0))
                .eq(projectId != null, "s.project_id", projectId)
                .eq(contractId != null, "s.contract_id", contractId)
                .eq(hasText(status), "s.status", status)
                .and(hasText(keyword), q -> q.like("s.settlement_no", keyword)
                        .or().like("c.contract_no", keyword)
                        .or().like("c.contract_name", keyword)
                        .or().like("p.project_name", keyword))
                .orderByDesc("s.created_at", "s.id");
        return settlements.views(filter);
    }

    public ProjectSettlementVO create(CreateSettlement request) {
        var contract = Checks.requireFound(contracts.lockById(request.contractId()), "合同");
        if (contract.getStatus() != ContractStatus.ACTIVE && contract.getStatus() != ContractStatus.COMPLETED) {
            throw new BizException(ErrorCode.INVALID_STATE, "仅履约中或已完工合同允许发起工程结算送审");
        }
        if (contract.getSettledAmount() != null || settlements.selectCount(Wrappers.<ProjectSettlement>lambdaQuery()
                .eq(ProjectSettlement::getContractId, contract.getId())
                .ne(ProjectSettlement::getStatus, "REJECTED")) > 0) {
            throw new BizException(ErrorCode.INVALID_STATE, "该合同已有待审或已审定结算单");
        }
        Long acceptanceId = resolveApprovedAcceptance(contract.getId(), request.acceptanceId());

        int needPush = request.needAuditPush() != null ? (request.needAuditPush() == 1 ? 1 : 0) : 1;
        var settlement = new ProjectSettlement();
        settlement.setSettlementNo(numbers.next(SETTLEMENT));
        settlement.setProjectId(contract.getProjectId());
        settlement.setContractId(contract.getId());
        settlement.setAcceptanceId(acceptanceId);
        settlement.setSubmittedAmount(request.submittedAmount().setScale(2));
        settlement.setRetentionRate(request.retentionRate() != null
                ? request.retentionRate().setScale(2)
                : DEFAULT_RETENTION_RATE);
        settlement.setRetentionAmount(ZERO);
        settlement.setRetentionDueDate(request.retentionDueDate());
        settlement.setNeedAuditPush(needPush);
        settlement.setAuditPushStatus(needPush == 1 ? "PENDING" : "NONE");
        settlement.setStatus("SUBMITTED");
        settlement.setApplicant(Checks.operator(null));
        settlements.insert(settlement);

        boolean shouldStartWf = workflowPolicy.shouldStartWorkflow(request.startWorkflow(), true);
        if (shouldStartWf) {
            var engine = workflowPort.getIfAvailable();
            if (engine != null) {
                var user = AuthContext.current();
                String initiatorId = user != null && StringUtils.hasText(user.userId()) ? user.userId() : "1001";
                var started = engine.start(new WorkflowEnginePort.StartCommand(
                        "WF_SETTLEMENT_APPROVAL",
                        "SETTLEMENT_APPROVAL",
                        settlement.getId(),
                        settlement.getSettlementNo(),
                        "工程结算审定：" + contract.getContractName() + "（" + settlement.getSettlementNo() + "）",
                        contract.getProjectId(),
                        settlement.getSubmittedAmount(),
                        initiatorId,
                        settlement.getApplicant(),
                        needPush == 1,
                        List.of()
                ));
                settlement.setWfInstanceId(started.instanceId());
                settlement.setUpdatedAt(null);
                Checks.requireUpdated(settlements.updateById(settlement));
            } else {
                throw new BizException(ErrorCode.INTERNAL_ERROR, "会签流程引擎尚未就绪");
            }
        }
        return view(settlement.getId());
    }

    public ProjectSettlementVO pushAudit(long id, PushSettlementAudit request) {
        var settlement = Checks.requireFound(settlements.lockById(id), "工程结算单");
        if ("APPROVED".equals(settlement.getStatus()) || "REJECTED".equals(settlement.getStatus())) {
            throw new BizException(ErrorCode.INVALID_STATE, "已办结的结算单不能再推送审计");
        }
        String feedback = request != null && hasText(request.auditFeedback()) ? request.auditFeedback().strip() : null;
        settlement.setNeedAuditPush(1);
        if (feedback != null) {
            settlement.setAuditFeedback(feedback);
            settlement.setAuditPushStatus("SENT");
        } else {
            settlement.setAuditPushStatus("PENDING");
        }
        if ("SUBMITTED".equals(settlement.getStatus()) || "PRELIM_DONE".equals(settlement.getStatus())) {
            settlement.setStatus("AUDIT_SENT");
        }
        settlement.setUpdatedAt(null);
        Checks.requireUpdated(settlements.updateById(settlement));

        enqueueAuditPush(settlement, feedback);
        return view(id);
    }

    public ProjectSettlementVO approve(long id, ApproveSettlement request) {
        var settlement = Checks.requireFound(settlements.lockById(id), "工程结算单");
        workflowPolicy.requireDirectAllowed(settlement.getWfInstanceId());
        return finalizeApproval(
                settlement,
                request.prelimAmount(),
                request.approvedAmount(),
                request.retentionRate(),
                request.retentionDueDate(),
                request.auditFeedback()
        );
    }

    private ProjectSettlementVO finalizeApproval(ProjectSettlement settlement, BigDecimal prelimAmount, BigDecimal approvedAmount,
                                                BigDecimal retentionRate, LocalDate retentionDueDate,
                                                String auditFeedback) {
        long id = settlement.getId();
        if ("APPROVED".equals(settlement.getStatus()) || "REJECTED".equals(settlement.getStatus())) {
            throw new BizException(ErrorCode.INVALID_STATE, "该工程结算单已办结，无法重复审定");
        }
        var contract = Checks.requireFound(contracts.lockById(settlement.getContractId()), "合同");

        if (contract.getSettledAmount() != null || (contract.getStatus() != ContractStatus.ACTIVE
                && contract.getStatus() != ContractStatus.COMPLETED)) {
            throw new BizException(ErrorCode.INVALID_STATE, "合同已审定或状态不允许结算");
        }
        resolveApprovedAcceptance(contract.getId(), settlement.getAcceptanceId());
        BigDecimal finalApproved = (approvedAmount == null ? settlement.getSubmittedAmount() : approvedAmount)
                .setScale(2, RoundingMode.HALF_UP);
        if (finalApproved.signum() <= 0) {
            throw new BizException(ErrorCode.INVALID_ARGUMENT, "工程结算审定造价必须大于 0");
        }
        if (finalApproved.compareTo(contract.getCurrentAmount()) > 0
                || finalApproved.compareTo(settlement.getSubmittedAmount()) > 0) {
            throw new BizException(ErrorCode.FUND_LIMIT_EXCEEDED, "审定造价不得高于合同现价或送审金额");
        }
        BigDecimal committed = contract.getPaidAmount().add(contract.getFrozenAmount());
        BigDecimal finalRate = retentionRate != null
                ? retentionRate.setScale(2, RoundingMode.HALF_UP)
                : (settlement.getRetentionRate() != null
                    ? settlement.getRetentionRate().setScale(2, RoundingMode.HALF_UP)
                    : DEFAULT_RETENTION_RATE);
        if (finalRate.signum() < 0 || finalRate.compareTo(BigDecimal.valueOf(100)) > 0) {
            throw new BizException(ErrorCode.INVALID_ARGUMENT, "质保金预留比例须在 0~100 之间");
        }

        BigDecimal retentionAmt = finalApproved.multiply(finalRate)
                .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
        if (committed.add(retentionAmt).compareTo(finalApproved) > 0) {
            throw new BizException(ErrorCode.FUND_LIMIT_EXCEEDED, "扣留质保金后的审定价不足以覆盖已付与在途冻结");
        }
        LocalDate dueDate = retentionDueDate != null
                ? retentionDueDate
                : (settlement.getRetentionDueDate() != null
                    ? settlement.getRetentionDueDate()
                    : LocalDate.now().plusYears(1));

        if (prelimAmount != null) {
            settlement.setPrelimAmount(prelimAmount.setScale(2, RoundingMode.HALF_UP));
        }
        settlement.setApprovedAmount(finalApproved);
        settlement.setRetentionRate(finalRate);
        settlement.setRetentionAmount(retentionAmt);
        settlement.setRetentionDueDate(dueDate);
        if (hasText(auditFeedback)) {
            settlement.setAuditFeedback(auditFeedback.strip());
        }
        settlement.setStatus("APPROVED");
        settlement.setApprovedAt(LocalDateTime.now());
        settlement.setUpdatedAt(null);
        Checks.requireUpdated(settlements.updateById(settlement));

        // 审定结果回写合同，解锁结算款与质保金支付阶段。
        contract.setSettledAmount(finalApproved);
        contract.setRetentionAmount(retentionAmt);
        contract.setRetentionDueDate(dueDate);
        contract.setUpdatedAt(null);
        Checks.requireUpdated(contracts.updateById(contract));
        cache.invalidateAfterCommit();
        return view(id);
    }

    void recordPrelim(long id, Map<String, Object> fields) {
        var settlement = Checks.requireFound(settlements.lockById(id), "工程结算单");
        var prelim = parseBigDecimal(fields.get("prelimAmount"));
        String status = "AUDIT_SENT".equals(settlement.getStatus()) ? "AUDIT_SENT"
                : prelim == null ? "SUBMITTED" : "PRELIM_DONE";
        Checks.requireUpdated(settlements.update(null, Wrappers.<ProjectSettlement>lambdaUpdate()
                .eq(ProjectSettlement::getId, id)
                .set(ProjectSettlement::getPrelimAmount, prelim)
                .set(ProjectSettlement::getStatus, status)));
    }

    void finalizeFromWorkflow(long id, Map<String, Object> aggregatedFields) {
        BigDecimal prelim = aggregatedFields == null ? null : parseBigDecimal(aggregatedFields.get("prelimAmount"));
        BigDecimal approved = aggregatedFields == null ? null : parseBigDecimal(aggregatedFields.get("approvedAmount"));
        BigDecimal rate = aggregatedFields == null ? null : parseBigDecimal(aggregatedFields.get("retentionRate"));
        LocalDate dueDate = aggregatedFields == null ? null : parseDate(aggregatedFields.get("retentionDueDate"));
        String feedback = aggregatedFields != null && aggregatedFields.get("auditFeedback") != null
                ? aggregatedFields.get("auditFeedback").toString()
                : null;
        var settlement = Checks.requireFound(settlements.lockById(id), "工程结算单");
        finalizeApproval(settlement, prelim, approved != null ? approved : prelim, rate, dueDate, feedback);
    }

    void reject(long id, String comment) {
        var settlement = Checks.requireFound(settlements.lockById(id), "工程结算单");
        if ("APPROVED".equals(settlement.getStatus()) || "REJECTED".equals(settlement.getStatus())) {
            return;
        }
        settlement.setStatus("REJECTED");
        if (hasText(comment)) {
            settlement.setAuditFeedback(comment.strip());
        }
        settlement.setUpdatedAt(null);
        Checks.requireUpdated(settlements.updateById(settlement));
    }

    private Long resolveApprovedAcceptance(long contractId, Long requestedAcceptanceId) {
        List<Long> ids;
        if (requestedAcceptanceId != null) {
            ids = jdbc.queryForList(
                    "SELECT id FROM completion_acceptance WHERE id = ? AND contract_id = ? AND status = 'APPROVED' AND conclusion = 'PASS'",
                    Long.class, requestedAcceptanceId, contractId);
        } else {
            ids = jdbc.queryForList(
                    "SELECT id FROM completion_acceptance WHERE contract_id = ? AND status = 'APPROVED' AND conclusion = 'PASS' ORDER BY id DESC LIMIT 1",
                    Long.class, contractId);
        }
        if (ids.isEmpty()) {
            throw new BizException(ErrorCode.INVALID_STATE, "请先完成工程竣工联合验收（验收通过）后再发起结算送审");
        }
        return ids.getFirst();
    }

    private void enqueueAuditPush(ProjectSettlement settlement, String feedback) {
        var event = new OutboxEvent();
        event.setEventId("evt-audit-settlement-" + UUID.randomUUID());
        event.setAggregateType("PROJECT_SETTLEMENT");
        event.setAggregateId(settlement.getId().toString());
        event.setEventType("AUDIT_PUSH");
        event.setStatus(OutboxStatus.NEW);
        event.setNextRetryAt(LocalDateTime.now().withNano(0));
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("settlementNo", settlement.getSettlementNo());
        payload.put("projectId", settlement.getProjectId());
        payload.put("contractId", settlement.getContractId());
        payload.put("submittedAmount", settlement.getSubmittedAmount());
        if (settlement.getPrelimAmount() != null) payload.put("prelimAmount", settlement.getPrelimAmount());
        if (feedback != null) payload.put("auditFeedback", feedback);
        try {
            event.setPayload(json.writeValueAsString(payload));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("无法序列化结算审计推送事件", e);
        }
        events.insert(event);
    }

    private BigDecimal parseBigDecimal(Object val) {
        if (val == null) return null;
        if (val instanceof BigDecimal bd) return bd;
        if (val instanceof Number n) return new BigDecimal(n.toString());
        String text = val.toString().trim();
        return text.isEmpty() ? null : new BigDecimal(text);
    }

    private LocalDate parseDate(Object val) {
        if (val == null) return null;
        if (val instanceof LocalDate d) return d;
        String text = val.toString().trim();
        return text.isEmpty() ? null : LocalDate.parse(text);
    }

    private ProjectSettlementVO view(long id) {
        return Checks.requireFound(
                settlements.views(Wrappers.<ProjectSettlement>query().eq("s.id", id)).stream().findFirst().orElse(null),
                "工程结算单");
    }
}
