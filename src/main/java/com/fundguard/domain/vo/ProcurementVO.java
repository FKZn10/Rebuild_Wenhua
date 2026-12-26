package com.fundguard.domain.vo;

import com.fundguard.domain.entity.ProcurementRecord;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class ProcurementVO extends ProcurementRecord {
    private String projectName;
    private String winnerName;
}
