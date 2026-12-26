package com.fundguard.domain.vo;

import java.util.List;

public record BudgetDetailVO(
        BudgetLedgerRowVO summary,
        List<ContractVO> contracts,
        List<PaymentApplyVO> payments
) {
}
