package com.fundguard.service;

import com.fundguard.common.exception.BizException;
import com.fundguard.common.exception.ErrorCode;
import com.fundguard.domain.enums.ApprovalAction;
import com.fundguard.domain.enums.PaymentStatus;
import org.springframework.stereotype.Component;

import java.util.EnumMap;

import static com.fundguard.domain.enums.ApprovalAction.*;
import static com.fundguard.domain.enums.PaymentStatus.*;

@Component
public class PaymentStateMachine {
    private final EnumMap<PaymentStatus, EnumMap<ApprovalAction, PaymentStatus>> transitions =
            new EnumMap<>(PaymentStatus.class);

    public PaymentStateMachine() {
        allow(PENDING, APPROVE, APPROVED);
        allow(PENDING, REJECT, REJECTED);
        allow(PENDING, WITHDRAW, WITHDRAWN);
        allow(APPROVED, PAY, PAID);
        allow(APPROVED, VOID, REJECTED);
    }

    private void allow(PaymentStatus from, ApprovalAction action, PaymentStatus to) {
        transitions.computeIfAbsent(from, key -> new EnumMap<>(ApprovalAction.class)).put(action, to);
    }

    public PaymentStatus next(PaymentStatus from, ApprovalAction action) {
        var actions = transitions.get(from);
        var to = actions == null ? null : actions.get(action);
        if (to == null) {
            throw new BizException(ErrorCode.INVALID_STATE, "付款单处于" + from.getLabel() + "状态，无法" + action.getLabel());
        }
        return to;
    }
}
