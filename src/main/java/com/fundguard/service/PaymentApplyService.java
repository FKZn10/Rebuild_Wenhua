package com.fundguard.service;

import com.fundguard.common.auth.AuthContext;
import com.fundguard.common.exception.BizException;
import com.fundguard.common.exception.ErrorCode;
import com.fundguard.domain.dto.Requests.*;
import com.fundguard.domain.entity.ContractInfo;
import com.fundguard.domain.entity.PaymentApply;
import com.fundguard.domain.enums.*;
import com.fundguard.domain.vo.PaymentApplyVO;
import com.fundguard.mapper.ContractInfoMapper;
import com.fundguard.mapper.PaymentApplyMapper;
import com.fundguard.mapper.ProjectInfoMapper;
import com.fundguard.workflow.port.WorkflowEnginePort;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static com.fundguard.domain.enums.ApprovalAction.*;
import static com.fundguard.service.BusinessNumbers.Kind.*;

@Service
@RequiredArgsConstructor
@Transactional(isolation = Isolation.READ_COMMITTED)
public class PaymentApplyService {
    private static final BigDecimal ZERO = BigDecimal.ZERO.setScale(2);
    private final PaymentApplyMapper payments;
    private final ContractInfoMapper contracts;
    private final ProjectInfoMapper projects;
    private final BusinessNumbers numbers;
    private final PaymentStateMachine states;
    private final PaymentPostingService posting;
    private final AccountQueryService queries;
    private final ObjectProvider<WorkflowEnginePort> workflowPort;
    private final WorkflowPolicy workflowPolicy;

    public PaymentApplyVO submit(SubmitPayment request) {
        String key = request.idempotencyKey().strip();
        var existing = payments.byKey(key);
        if (existing != null) return replay(existing, request);

        var contract = lockContract(request.contractId());
        // 另一笔同键请求可能在本次等待行锁时提交，需先重查，再校验发票和余额。
        existing = payments.byKey(key);
        if (existing != null) return replay(existing, request);
        if (contract.getStatus() != ContractStatus.ACTIVE && !(contract.getStatus() == ContractStatus.COMPLETED
                && (request.payStage() == PayStage.SETTLEMENT || request.payStage() == PayStage.RETENTION))) {
            throw new BizException(ErrorCode.INVALID_STATE, "仅履约中的合同允许申请付款");
        }
        String invoice = StringUtils.hasText(request.invoiceNo()) ? request.invoiceNo().strip() : null;
        if (invoice != null && payments.countActiveInvoice(invoice) > 0) {
            throw new BizException(ErrorCode.DUPLICATE_KEY, "该发票已被其他付款单占用");
        }
        BigDecimal amount = request.applyAmount().setScale(2);
        validateSubmitStageAndLimit(contract, request.payStage(), amount);

        String fundSource = StringUtils.hasText(request.fundSource())
                ? request.fundSource().strip()
                : resolveProjectFundSource(contract.getProjectId());
        int isSettlement = request.payStage() == PayStage.SETTLEMENT ? 1 : 0;
        int needPush = request.needAuditPush() != null && request.needAuditPush() == 1 ? 1 : 0;

        var payment = new PaymentApply();
        payment.setApplyNo(numbers.next(PAYMENT));
        payment.setIdempotencyKey(key);
        payment.setContractId(contract.getId());
        payment.setProjectId(contract.getProjectId());
        payment.setCounterpartyId(contract.getCounterpartyId());
        payment.setPayStage(request.payStage());
        payment.setApplyAmount(amount);
        payment.setApprovedAmount(amount);
        payment.setDeductAmount(ZERO);
        payment.setFundSource(fundSource);
        payment.setIsSettlement(isSettlement);
        payment.setNeedAuditPush(needPush);
        payment.setAuditPushStatus(needPush == 1 ? "PENDING" : "NONE");
        payment.setInvoiceNo(invoice);
        payment.setRemark(request.remark());
        payment.setApplicant(Checks.operator(request.applicant()));
        payment.setStatus(PaymentStatus.PENDING);
        payments.insert(payment);
        posting.post(contract, payment, SUBMIT, PaymentStatus.DRAFT, payment.getApplicant(), payment.getRemark());

        if (workflowPolicy.shouldStartWorkflow(request.startWorkflow(), false)) {
            var engine = workflowPort.getIfAvailable();
            if (engine == null) {
                throw new BizException(ErrorCode.INTERNAL_ERROR, "会签流程引擎尚未就绪");
            }
            var user = AuthContext.current();
            String initiatorId = user != null && StringUtils.hasText(user.userId()) ? user.userId() : "1001";
            var started = engine.start(new WorkflowEnginePort.StartCommand(
                    "WF_PAYMENT_APPLY",
                    "PAYMENT_APPLY",
                    payment.getId(),
                    payment.getApplyNo(),
                    "工程资金支付会签：" + contract.getContractName() + "（" + payment.getApplyNo() + "）",
                    contract.getProjectId(),
                    payment.getApplyAmount(),
                    initiatorId,
                    payment.getApplicant(),
                    needPush == 1,
                    List.of()
            ));
            payment.setWfInstanceId(started.instanceId());
            payment.setUpdatedAt(null);
            Checks.requireUpdated(payments.updateById(payment));
        }
        return queries.payment(payment.getId());
    }

    /** 投控核价：支持部分核减并即时释放差额冻结资金，写入 PAY_UNFREEZE 流水保证 0 误差对账。 */
    public PaymentApplyVO assess(long id, AssessPayment request) {
        var payment = Checks.requireFound(payments.lockById(id), "付款单");
        workflowPolicy.requireDirectAllowed(payment.getWfInstanceId());
        return assess(payment, request);
    }

    void assessFromWorkflow(long id, AssessPayment request) {
        assess(Checks.requireFound(payments.lockById(id), "付款单"), request);
    }

    private PaymentApplyVO assess(PaymentApply payment, AssessPayment request) {
        if (payment.getStatus() != PaymentStatus.PENDING) {
            throw new BizException(ErrorCode.INVALID_STATE, "仅审批中的付款单允许核定金额");
        }
        BigDecimal currentEffective = payment.effectiveAmount();
        BigDecimal target = request.approvedAmount().setScale(2);
        if (target.signum() <= 0 || target.compareTo(currentEffective) > 0) {
            throw new BizException(ErrorCode.INVALID_ARGUMENT, "核定金额须大于 0 且不得超过当前有效申请金额");
        }
        BigDecimal diff = currentEffective.subtract(target);
        payment.setApprovedAmount(target);
        payment.setDeductAmount(payment.getApplyAmount().subtract(target));
        if (StringUtils.hasText(request.deductReason())) {
            payment.setDeductReason(request.deductReason().strip());
        }
        payment.setUpdatedAt(null);
        Checks.requireUpdated(payments.updateById(payment));

        if (diff.signum() > 0) {
            var contract = lockContract(payment.getContractId());
            posting.postPartialUnfreeze(contract, payment, diff,
                    Checks.operator(request.operator()), payment.getDeductReason());
        }
        return queries.payment(payment.getId());
    }

    void updateFundSource(long id, String fundSource) {
        if (!StringUtils.hasText(fundSource)) {
            return;
        }
        var payment = Checks.requireFound(payments.lockById(id), "付款单");
        payment.setFundSource(fundSource.strip());
        payment.setUpdatedAt(null);
        Checks.requireUpdated(payments.updateById(payment));
    }

    void recordReturnToPrevious(long id, String operator, String comment) {
        var payment = Checks.requireFound(payments.lockById(id), "付款单");
        posting.recordReturn(payment, Checks.operator(operator), comment);
    }

    private PaymentApplyVO replay(PaymentApply existing, SubmitPayment request) {
        if (!existing.getContractId().equals(request.contractId()) || existing.getPayStage() != request.payStage()
                || existing.getApplyAmount().compareTo(request.applyAmount()) != 0) {
            throw new BizException(ErrorCode.DUPLICATE_KEY, "幂等键已用于不同的付款申请");
        }
        return queries.payment(existing.getId());
    }

    public PaymentApplyVO approve(long id, ReviewPayment request) {
        return review(id, APPROVE, request, false);
    }

    public PaymentApplyVO reject(long id, ReviewPayment request) {
        return review(id, REJECT, request, false);
    }

    void reviewFromWorkflow(long id, boolean approved, ReviewPayment request) {
        review(id, approved ? APPROVE : REJECT, request, true);
    }

    private PaymentApplyVO review(long id, ApprovalAction action, ReviewPayment request, boolean workflow) {
        return process(id, action, request == null ? null : request.approver(),
                request == null ? null : request.comment(), null, workflow);
    }

    public PaymentApplyVO withdraw(long id, WithdrawPayment request) {
        String operator = request == null ? null : request.operator();
        String comment = request == null ? null : request.comment();
        workflowPort.ifAvailable(e -> e.cancelByBiz("PAYMENT_APPLY", id, Checks.operator(operator), comment));
        return process(id, WITHDRAW, operator, comment, null, false);
    }

    public PaymentApplyVO settle(long id, SettlePayment request) {
        return process(id, PAY, request == null ? null : request.operator(),
                request == null ? null : request.comment(), request == null ? null : request.voucherNo(), false);
    }

    /** 已审批待付款作废/取消：财务打款前发现账号或资料问题，可取消待付并立即释放冻结资金，保持 0 误差对账。 */
    public PaymentApplyVO cancelApproved(long id, WithdrawPayment request) {
        String operator = request == null ? null : request.operator();
        String comment = request != null && StringUtils.hasText(request.comment())
                ? request.comment().strip() : "财务拨付前取消待付款并释放冻结额度";
        return process(id, VOID, operator, comment, null, false);
    }

    private PaymentApplyVO process(long id, ApprovalAction action, String name, String comment, String voucher,
                                   boolean workflow) {
        // 固定按付款单、合同、项目的顺序加锁。状态变更和所有账务写入共用一个事务。
        var payment = Checks.requireFound(payments.lockById(id), "付款单");
        if (!workflow && (action == APPROVE || action == REJECT)) {
            workflowPolicy.requireDirectAllowed(payment.getWfInstanceId());
        }
        var from = payment.getStatus();
        payment.setStatus(states.next(from, action));
        var contract = lockContract(payment.getContractId());
        String operator = Checks.operator(name);
        if (action == APPROVE || action == REJECT || action == VOID) {
            payment.setApprover(operator);
            payment.setApproveRemark(comment);
            payment.setApprovedAt(LocalDateTime.now());
        } else if (action == PAY) {
            validateBeforePay(contract, payment, payment.effectiveAmount());
            payment.setPaidAt(LocalDateTime.now());
            payment.setVoucherNo(numbers.suppliedOrNext(VOUCHER, voucher));
        }
        payment.setUpdatedAt(null);
        Checks.requireUpdated(payments.updateById(payment));
        posting.post(contract, payment, action, from, operator, comment);
        return queries.payment(id);
    }

    /** 漏洞 3 根治：不同付款阶段独立前置校验与额度上限核定。 */
    private void validateSubmitStageAndLimit(ContractInfo contract, PayStage stage, BigDecimal amount) {
        if (contract.getSettledAmount() != null && (stage == PayStage.ADVANCE || stage == PayStage.PROGRESS)) {
            throw new BizException(ErrorCode.INVALID_STATE, "合同已经审定，请按结算款或质保金申请");
        }
        BigDecimal occupied = contract.getPaidAmount().add(contract.getFrozenAmount()).add(amount);
        BigDecimal retention = nonNullZero(contract.getRetentionAmount());
        switch (stage) {
            case ADVANCE, PROGRESS -> {
                if (occupied.compareTo(contract.maxPayAmount()) > 0
                        || occupied.compareTo(contract.getCurrentAmount()) > 0) {
                    throw new BizException(ErrorCode.FUND_LIMIT_EXCEEDED, "本次申请将超过合同支付上限");
                }
            }
            case SETTLEMENT -> {
                if (contract.getSettledAmount() == null) {
                    throw new BizException(ErrorCode.INVALID_STATE, "请先完成竣工验收与工程结算审定后再申请结算款");
                }
                BigDecimal settlementCap = contract.getSettledAmount().subtract(retention)
                        .add(nonNullZero(payments.sumActiveRetention(contract.getId())));
                if (occupied.compareTo(settlementCap.min(contract.getSettledAmount())) > 0
                        || occupied.compareTo(contract.getCurrentAmount()) > 0) {
                    throw new BizException(ErrorCode.FUND_LIMIT_EXCEEDED, "结算款申请将超出审定金额扣除质保金后的可付上限");
                }
            }
            case RETENTION -> {
                if (contract.getSettledAmount() == null || retention.signum() <= 0) {
                    throw new BizException(ErrorCode.INVALID_STATE, "当前合同尚无已预留的可返还质保金，禁止提前支取");
                }
                requireRetentionDue(contract);
                BigDecimal usedRetention = nonNullZero(payments.sumActiveRetention(contract.getId()));
                BigDecimal availableRetention = retention.subtract(usedRetention);
                if (availableRetention.signum() <= 0) {
                    throw new BizException(ErrorCode.INVALID_STATE, "当前合同尚无已预留的可返还质保金，禁止提前支取");
                }
                if (amount.compareTo(availableRetention) > 0) {
                    throw new BizException(ErrorCode.FUND_LIMIT_EXCEEDED, "本次质保金返还申请超出可用质保金余额");
                }
                if (occupied.compareTo(contract.getSettledAmount()) > 0
                        || occupied.compareTo(contract.getCurrentAmount()) > 0) {
                    throw new BizException(ErrorCode.FUND_LIMIT_EXCEEDED, "本次申请将超出合同审定总额或合同现价");
                }
            }
        }
    }

    /** 漏洞 2 二次复核：财务出纳实付前再次核验合同当前支付上限，防止审批途中变更核减击穿红线。 */
    private void validateBeforePay(ContractInfo contract, PaymentApply payment, BigDecimal effectiveAmount) {
        if (contract.getStatus() != ContractStatus.ACTIVE && contract.getStatus() != ContractStatus.COMPLETED) {
            throw new BizException(ErrorCode.INVALID_STATE, "合同状态不允许实付");
        }
        BigDecimal afterPaid = contract.getPaidAmount().add(effectiveAmount);
        BigDecimal retention = nonNullZero(contract.getRetentionAmount());
        switch (payment.getPayStage()) {
            case ADVANCE, PROGRESS -> {
                if (contract.getSettledAmount() != null
                        && afterPaid.compareTo(contract.getSettledAmount().subtract(retention)) > 0) {
                    throw new BizException(ErrorCode.FUND_LIMIT_EXCEEDED, "实付将占用预留质保金");
                }
                if (afterPaid.compareTo(contract.maxPayAmount()) > 0
                        || afterPaid.compareTo(contract.getCurrentAmount()) > 0) {
                    throw new BizException(ErrorCode.FUND_LIMIT_EXCEEDED, "本次实付将超出合同当前支付上限");
                }
            }
            case SETTLEMENT -> {
                if (contract.getSettledAmount() == null) {
                    throw new BizException(ErrorCode.INVALID_STATE, "请先完成竣工验收与工程结算审定后再实付结算款");
                }
                BigDecimal settlementCap = contract.getSettledAmount().subtract(retention)
                        .add(nonNullZero(payments.sumPaidRetention(contract.getId())));
                if (afterPaid.compareTo(settlementCap.min(contract.getSettledAmount())) > 0
                        || afterPaid.compareTo(contract.getCurrentAmount()) > 0) {
                    throw new BizException(ErrorCode.FUND_LIMIT_EXCEEDED, "本次实付将超出审定金额扣除质保金后的可付上限");
                }
            }
            case RETENTION -> {
                if (contract.getSettledAmount() == null || retention.signum() <= 0) {
                    throw new BizException(ErrorCode.INVALID_STATE, "当前合同尚无已预留的可返还质保金，禁止提前支取");
                }
                requireRetentionDue(contract);
                if (nonNullZero(payments.sumActiveRetention(contract.getId())).compareTo(retention) > 0
                        || afterPaid.compareTo(contract.getSettledAmount()) > 0
                        || afterPaid.compareTo(contract.getCurrentAmount()) > 0) {
                    throw new BizException(ErrorCode.FUND_LIMIT_EXCEEDED, "本次质保金实付将超出合同审定总额或合同现价");
                }
            }
        }
    }

    private void requireRetentionDue(ContractInfo contract) {
        if (!AuthContext.anonymousDemo() && (contract.getRetentionDueDate() == null
                || LocalDate.now().isBefore(contract.getRetentionDueDate()))) {
            throw new BizException(ErrorCode.INVALID_STATE, "质保金未到约定返还日期");
        }
    }

    private String resolveProjectFundSource(Long projectId) {
        var project = projects.selectById(projectId);
        return project != null && StringUtils.hasText(project.getFundSource()) ? project.getFundSource() : "FISCAL";
    }

    private BigDecimal nonNullZero(BigDecimal value) {
        return value == null ? ZERO : value;
    }

    private ContractInfo lockContract(long id) {
        return Checks.requireFound(contracts.lockById(id), "合同");
    }
}
