package com.fundguard.service;

import com.fundguard.common.auth.AuthContext;
import com.fundguard.common.exception.BizException;
import com.fundguard.common.exception.ErrorCode;
import com.fundguard.domain.dto.Requests.ActivateContract;
import com.fundguard.domain.dto.Requests.CreateContract;
import com.fundguard.domain.dto.Requests.EditDraft;
import com.fundguard.domain.dto.Requests.StartContractSign;
import com.fundguard.domain.entity.ApprovalRecord;
import com.fundguard.domain.entity.ContractInfo;
import com.fundguard.domain.entity.ProcurementRecord;
import com.fundguard.domain.enums.ApprovalAction;
import com.fundguard.domain.enums.ContractStatus;
import com.fundguard.domain.enums.LedgerBizType;
import com.fundguard.domain.vo.ContractVO;
import com.fundguard.mapper.ApprovalRecordMapper;
import com.fundguard.mapper.ContractInfoMapper;
import com.fundguard.mapper.ProcurementRecordMapper;
import com.fundguard.workflow.port.WorkflowEnginePort;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static com.fundguard.service.BusinessNumbers.Kind.CONTRACT;

@Service
@RequiredArgsConstructor
@Transactional(isolation = Isolation.READ_COMMITTED)
public class ContractService {
    private static final BigDecimal ZERO = BigDecimal.ZERO.setScale(2);
    private final ContractInfoMapper contracts;
    private final ProcurementRecordMapper procurements;
    private final ApprovalRecordMapper approvals;
    private final RegistryService registry;
    private final BusinessNumbers numbers;
    private final ContractPostingService posting;
    private final AccountQueryService queries;
    private final ObjectProvider<WorkflowEnginePort> workflowPort;
    private final WorkflowPolicy workflowPolicy;

    public ContractVO create(CreateContract request) {
        var draft = new ContractInfo();
        draft.setContractNo(numbers.suppliedOrNext(CONTRACT, request.contractNo()));
        draft.setStatus(ContractStatus.DRAFT);
        draft.setCreatedBy(Checks.operator(request.createdBy()));
        draft.setChangeAmount(ZERO);
        draft.setPaidAmount(ZERO);
        draft.setFrozenAmount(ZERO);
        draft.setRetentionAmount(ZERO);
        draft.setContractName(request.contractName());
        draft.setProjectId(request.projectId());
        draft.setCounterpartyId(request.counterpartyId());
        draft.setParentContractId(request.parentContractId());
        draft.setProcurementId(request.procurementId());
        int needPush = request.needAuditPush() != null && request.needAuditPush() == 1 ? 1 : 0;
        draft.setNeedAuditPush(needPush);
        draft.setAuditPushStatus(needPush == 1 ? "PENDING" : "NONE");
        draft.setOriginalAmount(request.originalAmount());
        draft.setMaxPayRatio(request.maxPayRatio());
        draft.setStartDate(request.startDate());
        draft.setEndDate(request.endDate());
        prepareDraft(draft);
        contracts.insert(draft);
        return queries.contract(draft.getId());
    }

    public ContractVO edit(long id, EditDraft request) {
        var draft = requireDraft(id);
        if (workflowPort.getObject().hasRunningInstance("CONTRACT_SIGN", id)) {
            throw new BizException(ErrorCode.INVALID_STATE, "会签期间禁止修改合同条款");
        }
        if (request.contractName() != null) draft.setContractName(request.contractName());
        if (request.projectId() != null) draft.setProjectId(request.projectId());
        if (request.counterpartyId() != null) draft.setCounterpartyId(request.counterpartyId());
        if (request.originalAmount() != null) draft.setOriginalAmount(request.originalAmount());
        if (request.maxPayRatio() != null) draft.setMaxPayRatio(request.maxPayRatio());
        if (request.startDate() != null) draft.setStartDate(request.startDate());
        if (request.endDate() != null) draft.setEndDate(request.endDate());
        prepareDraft(draft);
        draft.setUpdatedAt(null);
        Checks.requireUpdated(contracts.updateById(draft));
        return queries.contract(id);
    }

    public ContractVO activate(long id, ActivateContract request) {
        // 旧版匿名演示支持直接生效。先终止流程，再锁业务行，避免与末签回调反向等待。
        if (!workflowPolicy.enforced() && AuthContext.anonymousDemo()) {
            workflowPort.getObject().cancelByBiz("CONTRACT_SIGN", id, Checks.operator(null), "合同已直接生效");
        }
        var draft = requireDraft(id);
        if (workflowPolicy.enforced() || !AuthContext.anonymousDemo()
                || workflowPort.getObject().hasRunningInstance("CONTRACT_SIGN", id)) {
            workflowPolicy.requireDirectAllowed(draft.getWfInstanceId());
        }
        return postActivation(draft, request);
    }

    void activateFromWorkflow(long id, ActivateContract request) {
        postActivation(requireDraft(id), request);
    }

    private ContractVO postActivation(ContractInfo draft, ActivateContract request) {
        draft.setStatus(ContractStatus.ACTIVE);
        draft.setSignDate(request == null || request.signDate() == null ? LocalDate.now() : request.signDate());
        String operator = request == null ? null : request.operator();
        posting.post(draft, LedgerBizType.CONTRACT_SIGN, draft.getContractNo(),
                draft.getCurrentAmount(), Checks.operator(operator));
        if (draft.getProcurementId() != null) {
            var proc = procurements.lockById(draft.getProcurementId());
            validateProcurement(draft, Checks.requireFound(proc, "采购结果记录"));
            proc.setStatus("CONTRACTED");
            proc.setUpdatedAt(null);
            Checks.requireUpdated(procurements.updateById(proc));
        }
        return queries.contract(draft.getId());
    }

    public ContractVO startSign(long id, StartContractSign request) {
        var draft = requireDraft(id);
        posting.checkBudget(draft.getProjectId(), draft.getCurrentAmount(), draft.getProcurementId());
        if (draft.getProcurementId() != null) {
            validateProcurement(draft, Checks.requireFound(procurements.selectById(draft.getProcurementId()), "采购结果记录"));
        }
        var engine = workflowPort.getIfAvailable();
        if (engine == null) {
            throw new BizException(ErrorCode.INTERNAL_ERROR, "会签流程引擎尚未就绪");
        }
        if (engine.hasRunningInstance("CONTRACT_SIGN", id)) {
            throw new BizException(ErrorCode.INVALID_STATE, "该合同已在会签审批中");
        }
        var user = AuthContext.current();
        String initiatorId = user != null && StringUtils.hasText(user.userId()) ? user.userId() : "1001";
        String initiatorName = Checks.operator(draft.getCreatedBy());
        var started = engine.start(new WorkflowEnginePort.StartCommand(
                "WF_CONTRACT_SIGN",
                "CONTRACT_SIGN",
                draft.getId(),
                draft.getContractNo(),
                "合同会签：" + draft.getContractName(),
                draft.getProjectId(),
                draft.getCurrentAmount(),
                initiatorId,
                initiatorName,
                Integer.valueOf(1).equals(draft.getNeedAuditPush()),
                request == null || request.ccRoles() == null ? List.of() : request.ccRoles()
        ));
        draft.setWfInstanceId(started.instanceId());
        draft.setUpdatedAt(null);
        Checks.requireUpdated(contracts.updateById(draft));
        recordSignTrace(draft, ApprovalAction.SUBMIT, "DRAFT", "DRAFT", initiatorName,
                request != null && StringUtils.hasText(request.comment()) ? request.comment().strip() : "发起合同多部门并行会签");
        return queries.contract(id);
    }

    void recordSignOutcome(long id, ApprovalAction action, String toStatus, String operator, String comment) {
        var contract = contracts.selectById(id);
        if (contract == null) {
            return;
        }
        recordSignTrace(contract, action, contract.getStatus().name(), toStatus, Checks.operator(operator), comment);
    }

    private void recordSignTrace(ContractInfo contract, ApprovalAction action, String fromStatus,
                                 String toStatus, String operator, String comment) {
        var record = new ApprovalRecord();
        record.setBizType("CONTRACT_SIGN");
        record.setBizId(contract.getId());
        record.setBizNo(contract.getContractNo());
        record.setAction(action);
        record.setFromStatus(fromStatus);
        record.setToStatus(toStatus);
        record.setOperator(operator);
        record.setComment(comment);
        approvals.insert(record);
    }

    private ContractInfo requireDraft(long id) {
        var contract = Checks.requireFound(contracts.lockById(id), "合同");
        if (contract.getStatus() != ContractStatus.DRAFT) {
            throw new BizException(ErrorCode.INVALID_STATE, "仅草稿合同允许编辑或签约");
        }
        return contract;
    }

    private void validateProcurement(ContractInfo draft, ProcurementRecord procurement) {
        if (!"COMPLETED".equals(procurement.getStatus())) {
            throw new BizException(ErrorCode.INVALID_STATE, "采购结果已转签或不可用");
        }
        if (!draft.getProjectId().equals(procurement.getProjectId())
                || !draft.getCounterpartyId().equals(procurement.getWinnerCounterpartyId())) {
            throw new BizException(ErrorCode.INVALID_ARGUMENT, "合同项目或签约单位与采购结果不一致");
        }
        if (draft.getOriginalAmount().compareTo(procurement.getDealAmount()) > 0) {
            throw new BizException(ErrorCode.FUND_LIMIT_EXCEEDED, "签约金额不得超过采购成交金额");
        }
    }

    private void prepareDraft(ContractInfo draft) {
        if (draft.getContractName().isBlank()) {
            throw new BizException(ErrorCode.INVALID_ARGUMENT, "合同名称不能为空");
        }
        if (draft.getStartDate() != null && draft.getEndDate() != null
                && draft.getEndDate().isBefore(draft.getStartDate())) {
            throw new BizException(ErrorCode.INVALID_ARGUMENT, "结束日期不能早于开始日期");
        }
        registry.checkReferences(draft.getProjectId(), draft.getCounterpartyId());
        if (draft.getParentContractId() != null) {
            var parent = Checks.requireFound(contracts.selectById(draft.getParentContractId()), "主合同");
            if (!parent.getProjectId().equals(draft.getProjectId()) || parent.getStatus() != ContractStatus.ACTIVE) {
                throw new BizException(ErrorCode.INVALID_STATE, "补充协议须关联同项目履约中的主合同");
            }
        }
        if (draft.getProcurementId() != null) {
            validateProcurement(draft, Checks.requireFound(procurements.selectById(draft.getProcurementId()), "采购结果记录"));
        }
        draft.setContractName(draft.getContractName().strip());
        draft.setOriginalAmount(draft.getOriginalAmount().setScale(2));
        draft.setCurrentAmount(draft.getOriginalAmount());
        draft.setMaxPayRatio(draft.getMaxPayRatio().setScale(2));
    }
}
