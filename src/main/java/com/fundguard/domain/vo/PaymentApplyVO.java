package com.fundguard.domain.vo;

import com.fundguard.domain.entity.PaymentApply;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class PaymentApplyVO extends PaymentApply {
    private String contractNo;
    private String contractName;
    private String projectName;
    private String counterpartyName;
}
