package com.fundguard.domain.vo;

import com.fundguard.domain.entity.ApprovalRecord;

import java.util.List;

public record ContractDetailVO(ContractVO contract, List<ContractChangeVO> changes,
                               List<FundLedgerVO> ledgers, List<ApprovalRecord> approvals) {}
