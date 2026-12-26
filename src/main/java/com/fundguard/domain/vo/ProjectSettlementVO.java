package com.fundguard.domain.vo;

import com.fundguard.domain.entity.ProjectSettlement;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.math.RoundingMode;

@Getter
@Setter
public class ProjectSettlementVO extends ProjectSettlement {
    private String projectName;
    private String contractNo;
    private String contractName;

    public BigDecimal getDeductAmount() {
        if (getApprovedAmount() == null || getSubmittedAmount() == null) {
            return null;
        }
        return getSubmittedAmount().subtract(getApprovedAmount()).setScale(2, RoundingMode.HALF_UP);
    }

    public BigDecimal getDeductRate() {
        if (getApprovedAmount() == null || getSubmittedAmount() == null || getSubmittedAmount().signum() <= 0) {
            return null;
        }
        return getSubmittedAmount().subtract(getApprovedAmount())
                .multiply(BigDecimal.valueOf(100))
                .divide(getSubmittedAmount(), 2, RoundingMode.HALF_UP);
    }
}
