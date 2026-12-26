package com.fundguard.domain.vo;

import com.fundguard.domain.enums.ProjectStatus;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Getter
@Setter
public class ProjectSummaryVO {
    private Long id;
    private String projectCode;
    private String projectName;
    private BigDecimal budgetAmount;
    private BigDecimal contractedAmount;
    private BigDecimal paidAmount;
    private BigDecimal frozenAmount;
    private String managerName;
    private ProjectStatus status;
    private String fundCode;
    private String fundName;
    private Integer fundYear;
    private String fundSource;
    private String buildingName;
    private Long repairId;
    private LocalDateTime createdAt;

    public BigDecimal getAvailableAmount() {
        return contractedAmount.subtract(paidAmount).subtract(frozenAmount).max(BigDecimal.ZERO.setScale(2));
    }
}
