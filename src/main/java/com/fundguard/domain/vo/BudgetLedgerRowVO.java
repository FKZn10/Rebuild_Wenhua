package com.fundguard.domain.vo;

import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

@Getter
@Setter
public class BudgetLedgerRowVO {
    private Long projectId;
    private String projectCode;
    private String projectName;
    private Integer fundYear;
    private String fundCode;
    private String fundName;
    private String fundSource;
    private String buildingName;
    private BigDecimal budgetAmount;
    private BigDecimal contractedAmount;
    private BigDecimal appliedAmount;
    private BigDecimal frozenAmount;
    private BigDecimal paidAmount;
    private BigDecimal remainingBudget;
}
