package com.fundguard.service;

import com.fundguard.common.auth.AuthContext;
import com.fundguard.common.exception.BizException;
import com.fundguard.common.exception.ErrorCode;
import com.fundguard.domain.dto.Requests.ReviewChange;
import com.fundguard.domain.dto.Requests.SubmitChange;
import com.fundguard.domain.entity.ApprovalRecord;
import com.fundguard.domain.entity.ContractChange;
import com.fundguard.domain.entity.ContractInfo;
import com.fundguard.domain.enums.*;
import com.fundguard.domain.vo.ContractChangeVO;
import com.fundguard.mapper.ApprovalRecordMapper;
import com.fundguard.mapper.ContractChangeMapper;
import com.fundguard.mapper.ContractInfoMapper;
import com.fundguard.workflow.port.WorkflowEnginePort;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static com.fundguard.service.BusinessNumbers.Kind.CHANGE;

@Service
@RequiredArgsConstructor
@Transactional(isolation = Isolation.READ_COMMITTED)
public class ContractChangeService {
    private final ContractChangeMapper changes;
    private final ContractInfoMapper contracts;
    private final ApprovalRecordMapper approvals;
    private final BusinessNumbers numbers;
    private final ContractPostingService posting;
    private final AccountQueryService queries;
    private final ObjectProvider<WorkflowEnginePort> workflowPort;
    private final WorkflowPolicy workflowPolicy;

    public ContractChangeVO submit(SubmitChange request) {
        var contract = requireActive(request.contractId());
        BigDecimal delta = request.changeAmount().setScale(2);
        if (delta.signum() == 0 || request.changeType() == ChangeType.SETTLEMENT_ADJ) {
            throw new BizException(ErrorCode.INVALID_ARGUMENT, "请选择签证、增补或核减，并填写非零变更额");
        }
        var change = new ContractChange();
        change.setContractId(contract.getId());
        change.setChangeType(request.changeType());
        change.setChangeAmount(request.changeType() == ChangeType.DEDUCT ? delta.abs().negate() : delta);
        recalculate(change, contract);
        change.setChangeNo(numbers.next(CHANGE));
        change.setReason(request.reason().strip());
        change.setIsPriceVisa(request.isPriceVisa() != null ? request.isPriceVisa() : 1);
        change.setNeedAuditConfirm(request.needAuditConfirm() != null ? request.needAuditConfirm() : 0);
        change.setApplicant(Checks.operator(request.applicant()));
        change.setStatus(ChangeStatus.PENDING);
        changes.insert(change);
        trace(change, ApprovalAction.SUBMIT, ChangeStatus.DRAFT, change.getApplicant(), change.getReason());

        if (workflowPolicy.shouldStartWorkflow(request.startWorkflow(), false)) {
            var engine = workflowPort.getIfAvailable();
            if (engine == null) {
                throw new BizException(ErrorCode.INTERNAL_ERROR, "会签流程引擎尚未就绪");
            }
            var user = AuthContext.current();
            String initiatorId = user != null && StringUtils.hasText(user.userId()) ? user.userId() : "1001";
            var started = engine.start(new WorkflowEnginePort.StartCommand(
                    "WF_CONTRACT_CHANGE",
                    "CONTRACT_CHANGE",
                    change.getId(),
                    change.getChangeNo(),
                    "变更签证会签：" + contract.getContractName() + "（" + change.getChangeNo() + "）",
                    contract.getProjectId(),
                    change.getChangeAmount().abs(),
                    initiatorId,
                    change.getApplicant(),
                    Integer.valueOf(1).equals(change.getNeedAuditConfirm()),
                    List.of()
            ));
            change.setWfInstanceId(started.instanceId());
            change.setUpdatedAt(null);
            Checks.requireUpdated(changes.updateById(change));
        }
        return queries.change(change.getId());
    }

    public ContractChangeVO approve(long id, ReviewChange request) {
        var change = requirePending(id);
        workflowPolicy.requireDirectAllowed(change.getWfInstanceId());
        return postChange(change, request);
    }

    void approveFromWorkflow(long id, ReviewChange request, Map<String, Object> fields) {
        var change = requirePending(id);
        if (fields.get("assessedAmount") != null) {
            BigDecimal assessed = new BigDecimal(fields.get("assessedAmount").toString()).setScale(2);
            change.setAssessedAmount(assessed);
            change.setChangeAmount(change.getChangeAmount().signum() < 0 ? assessed.negate() : assessed);
        }
        if (fields.get("needAuditConfirm") != null) {
            change.setNeedAuditConfirm(Integer.parseInt(fields.get("needAuditConfirm").toString()));
        }
        postChange(change, request);
    }

    private ContractChangeVO postChange(ContractChange change, ReviewChange request) {
        var contract = requireActive(change.getContractId());
        // 申请时不占额度。等待审批期间，其他变更或资金动作可能已经入账。
        recalculate(change, contract);
        decide(change, ChangeStatus.APPROVED, request);
        contract.setChangeAmount(contract.getChangeAmount().add(change.getChangeAmount()));
        contract.setCurrentAmount(change.getAfterAmount());
        posting.post(contract, LedgerBizType.CHANGE_APPROVE, change.getChangeNo(),
                change.getChangeAmount(), change.getApprover());
        return queries.change(change.getId());
    }

    public ContractChangeVO reject(long id, ReviewChange request) {
        var change = requirePending(id);
        workflowPolicy.requireDirectAllowed(change.getWfInstanceId());
        decide(change, ChangeStatus.REJECTED, request);
        return queries.change(id);
    }

    void rejectFromWorkflow(long id, ReviewChange request) {
        decide(requirePending(id), ChangeStatus.REJECTED, request);
    }

    private ContractInfo requireActive(long id) {
        var contract = Checks.requireFound(contracts.lockById(id), "合同");
        if (contract.getSettledAmount() != null || contract.getStatus() != ContractStatus.ACTIVE) {
            throw new BizException(ErrorCode.INVALID_STATE, "仅未审定结算且履约中的合同允许变更");
        }
        return contract;
    }

    private ContractChange requirePending(long id) {
        var change = Checks.requireFound(changes.lockById(id), "变更单");
        if (change.getStatus() != ChangeStatus.PENDING) {
            throw new BizException(ErrorCode.INVALID_STATE, "仅待审批变更单允许审批");
        }
        return change;
    }

    private void recalculate(ContractChange change, ContractInfo contract) {
        BigDecimal before = contract.getCurrentAmount();
        BigDecimal after = before.add(change.getChangeAmount());
        BigDecimal used = contract.getPaidAmount().add(contract.getFrozenAmount());
        if (after.compareTo(used) < 0) {
            throw new BizException(ErrorCode.FUND_LIMIT_EXCEEDED);
        }
        // 漏洞 2 根治：未审定结算前，核减不得击穿最高支付比例上限。
        if (change.getChangeAmount().signum() < 0 && contract.getSettledAmount() == null) {
            BigDecimal afterCap = after.multiply(contract.getMaxPayRatio())
                    .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
            if (used.compareTo(afterCap) > 0) {
                throw new BizException(ErrorCode.FUND_LIMIT_EXCEEDED,
                        "变更核减后合同支付上限低于已付与在途冻结之和，请先处理待付申请");
            }
        }
        if (after.precision() > 18) {
            throw new BizException(ErrorCode.INVALID_ARGUMENT, "变更后金额超出可存储范围");
        }
        change.setBeforeAmount(before);
        change.setAfterAmount(after);
    }

    private void decide(ContractChange change, ChangeStatus status, ReviewChange request) {
        change.setStatus(status);
        change.setApprover(Checks.operator(request == null ? null : request.approver()));
        change.setApprovedAt(LocalDateTime.now());
        change.setUpdatedAt(null);
        Checks.requireUpdated(changes.updateById(change));
        var action = status == ChangeStatus.APPROVED ? ApprovalAction.APPROVE : ApprovalAction.REJECT;
        trace(change, action, ChangeStatus.PENDING, change.getApprover(), request == null ? null : request.comment());
    }

    private void trace(ContractChange change, ApprovalAction action, ChangeStatus from, String operator,
                       String comment) {
        var record = new ApprovalRecord();
        record.setBizType("CONTRACT_CHANGE");
        record.setBizId(change.getId());
        record.setBizNo(change.getChangeNo());
        record.setAction(action);
        record.setFromStatus(from.name());
        record.setToStatus(change.getStatus().name());
        record.setOperator(operator);
        record.setComment(comment);
        approvals.insert(record);
    }
}
