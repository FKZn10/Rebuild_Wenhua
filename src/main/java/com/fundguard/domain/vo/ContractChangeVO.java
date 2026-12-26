package com.fundguard.domain.vo;

import com.fundguard.domain.entity.ContractChange;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class ContractChangeVO extends ContractChange {
    private String contractNo;
    private String contractName;
}
