package com.fundguard.domain.vo;

import com.fundguard.domain.entity.FundLedger;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class FundLedgerVO extends FundLedger {
    private String contractNo;
    private String contractName;
}
