package com.fundguard.domain.vo;

import com.fundguard.domain.entity.Counterparty;

import java.util.List;
import java.util.Map;

public record ProjectBoardVO(
        ProjectSummaryVO project,
        List<RepairReportVO> repairs,
        List<ProcurementVO> procurements,
        List<Counterparty> counterparties,
        List<ContractVO> contracts,
        List<ContractChangeVO> changes,
        List<PaymentApplyVO> payments,
        List<Map<String, Object>> siteEntries,
        List<Map<String, Object>> sitePermits,
        List<Map<String, Object>> acceptances,
        List<ProjectSettlementVO> settlements
) {
}
