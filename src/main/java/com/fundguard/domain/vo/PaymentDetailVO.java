package com.fundguard.domain.vo;

import com.fundguard.domain.entity.ApprovalRecord;

import java.util.List;

public record PaymentDetailVO(PaymentApplyVO payment, List<ApprovalRecord> approvals) {}
