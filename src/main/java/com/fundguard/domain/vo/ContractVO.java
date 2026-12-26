package com.fundguard.domain.vo;

import com.fundguard.domain.entity.ContractInfo;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

@Getter
@Setter
public class ContractVO extends ContractInfo {
    private String workflowStatus;
    private BigDecimal remainingRetention;
    private String projectCode;
    private String projectName;
    private String counterpartyName;

    public BigDecimal getAvailableAmount() {
        return availableAmount();
    }

    public BigDecimal getMaxPayAmount() {
        return maxPayAmount();
    }
}
