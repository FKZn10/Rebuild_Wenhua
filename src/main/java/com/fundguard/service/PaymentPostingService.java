package com.fundguard.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fundguard.cache.FundCachePort;
import com.fundguard.common.exception.BizException;
import com.fundguard.common.exception.ErrorCode;
import com.fundguard.domain.entity.*;
import com.fundguard.domain.enums.*;
import com.fundguard.mapper.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;

import static com.fundguard.domain.enums.LedgerBizType.*;
import static com.fundguard.service.BusinessNumbers.Kind.LEDGER;

@Service
@RequiredArgsConstructor
class PaymentPostingService {
    private final FundCachePort cache;
    private static final String BIZ_TYPE = "PAYMENT_APPLY";
    private final ContractInfoMapper contracts;
    private final ProjectInfoMapper projects;
    private final FundLedgerMapper ledgers;
    private final ApprovalRecordMapper approvals;
    private final OutboxEventMapper events;
    private final BusinessNumbers numbers;
    private final ObjectMapper json;

    @Transactional(propagation = Propagation.MANDATORY)
    public void post(ContractInfo contract, PaymentApply payment, ApprovalAction action,
                     PaymentStatus from, String operator, String comment) {
        BigDecimal effectiveAmount = payment.effectiveAmount();
        var entry = new FundLedger();
        entry.setBeforeFrozen(contract.getFrozenAmount());
        entry.setBeforePaid(contract.getPaidAmount());
        entry.setBeforeAvailable(contract.availableAmount());

        var type = moveFunds(contract, action, effectiveAmount);
        entry.setLedgerNo(numbers.next(LEDGER));
        entry.setBizType(type);
        entry.setBizNo(payment.getApplyNo());
        entry.setContractId(contract.getId());
        entry.setProjectId(contract.getProjectId());
        entry.setDeltaAmount(type == PAY_APPROVE ? BigDecimal.ZERO.setScale(2) : effectiveAmount);
        entry.setAfterFrozen(contract.getFrozenAmount());
        entry.setAfterPaid(contract.getPaidAmount());
        entry.setAfterAvailable(contract.availableAmount());
        entry.setOperator(operator);
        entry.setRemark(type.getLabel());
        entry.setCreatedAt(LocalDateTime.now());
        ledgers.insert(entry);

        var record = new ApprovalRecord();
        record.setBizType(BIZ_TYPE);
        record.setBizId(payment.getId());
        record.setBizNo(payment.getApplyNo());
        record.setAction(action);
        record.setFromStatus(from.name());
        record.setToStatus(payment.getStatus().name());
        record.setOperator(operator);
        record.setComment(comment);
        approvals.insert(record);
        enqueue(payment, action, effectiveAmount);
    }

    /** 投控部分核减时立即释放差额并写入 PAY_UNFREEZE 资金流水，保证 0 误差对账。 */
    @Transactional(propagation = Propagation.MANDATORY)
    public void postPartialUnfreeze(ContractInfo contract, PaymentApply payment, BigDecimal diff,
                                    String operator, String deductReason) {
        if (contract.getFrozenAmount().compareTo(diff) < 0) {
            throw new BizException(ErrorCode.DATA_CONSTRAINT, "合同冻结额不足，无法释放核减差额");
        }
        var entry = new FundLedger();
        entry.setBeforeFrozen(contract.getFrozenAmount());
        entry.setBeforePaid(contract.getPaidAmount());
        entry.setBeforeAvailable(contract.availableAmount());

        contract.setFrozenAmount(contract.getFrozenAmount().subtract(diff));
        contract.setUpdatedAt(null);
        Checks.requireUpdated(contracts.updateById(contract));

        String remark = StringUtils.hasText(deductReason)
                ? "投控核减释放差额：" + deductReason.strip()
                : "投控核减释放差额";
        if (remark.length() > 500) {
            remark = remark.substring(0, 500);
        }

        entry.setLedgerNo(numbers.next(LEDGER));
        entry.setBizType(PAY_UNFREEZE);
        entry.setBizNo(payment.getApplyNo());
        entry.setContractId(contract.getId());
        entry.setProjectId(contract.getProjectId());
        entry.setDeltaAmount(diff);
        entry.setAfterFrozen(contract.getFrozenAmount());
        entry.setAfterPaid(contract.getPaidAmount());
        entry.setAfterAvailable(contract.availableAmount());
        entry.setOperator(operator);
        entry.setRemark(remark);
        entry.setCreatedAt(LocalDateTime.now());
        ledgers.insert(entry);
        cache.invalidateAfterCommit();
    }

    /** 退回上一节点补资料：仅记审批轨迹，保留冻结额度不释放。 */
    @Transactional(propagation = Propagation.MANDATORY)
    public void recordReturn(PaymentApply payment, String operator, String comment) {
        var record = new ApprovalRecord();
        record.setBizType(BIZ_TYPE);
        record.setBizId(payment.getId());
        record.setBizNo(payment.getApplyNo());
        record.setAction(ApprovalAction.RETURN);
        record.setFromStatus(payment.getStatus().name());
        record.setToStatus(payment.getStatus().name());
        record.setOperator(operator);
        record.setComment(comment);
        approvals.insert(record);
    }

    private LedgerBizType moveFunds(ContractInfo contract, ApprovalAction action, BigDecimal amount) {
        var type = switch (action) {
            case APPROVE -> PAY_APPROVE;
            case SUBMIT -> {
                contract.setFrozenAmount(contract.getFrozenAmount().add(amount));
                yield PAY_FREEZE;
            }
            case REJECT, WITHDRAW, VOID, RETURN, PAY -> {
                if (contract.getFrozenAmount().compareTo(amount) < 0) {
                    throw new BizException(ErrorCode.DATA_CONSTRAINT, "合同冻结额不足，请核对流水");
                }
                contract.setFrozenAmount(contract.getFrozenAmount().subtract(amount));
                if (action != ApprovalAction.PAY) yield PAY_UNFREEZE;

                // 拨付只把冻结转为实付，合同可用额维持不变。
                contract.setPaidAmount(contract.getPaidAmount().add(amount));
                var project = Checks.requireFound(projects.lockById(contract.getProjectId()), "项目");
                project.setPaidAmount(project.getPaidAmount().add(amount));
                project.setUpdatedAt(null);
                Checks.requireUpdated(projects.updateById(project));
                yield PAY_SETTLE;
            }
            case COMMUNICATE, FEEDBACK -> PAY_APPROVE;
        };
        if (type != PAY_APPROVE) {
            contract.setUpdatedAt(null);
            Checks.requireUpdated(contracts.updateById(contract));
            cache.invalidateAfterCommit();
        }
        return type;
    }

    private void enqueue(PaymentApply payment, ApprovalAction action, BigDecimal effectiveAmount) {
        String type = switch (action) {
            case SUBMIT -> "PAYMENT_SUBMITTED";
            case APPROVE -> "PAYMENT_APPROVED";
            case REJECT, VOID, RETURN -> "PAYMENT_REJECTED";
            case PAY -> "PAYMENT_PAID";
            case WITHDRAW, COMMUNICATE, FEEDBACK -> null;
        };
        if (type == null) return;
        var event = new OutboxEvent();
        event.setEventId("evt-payment-" + UUID.randomUUID());
        event.setAggregateType(BIZ_TYPE);
        event.setAggregateId(payment.getId().toString());
        event.setEventType(type);
        event.setStatus(OutboxStatus.NEW);
        // DATETIME 精度为秒，避免小数秒进位导致刚提交的事件还未到期。
        event.setNextRetryAt(LocalDateTime.now().withNano(0));
        try {
            event.setPayload(json.writeValueAsString(Map.of("applyNo", payment.getApplyNo(),
                    "contractId", payment.getContractId(), "amount", effectiveAmount, "currency", "CNY")));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("无法序列化付款事件", e);
        }
        events.insert(event);
    }
}
