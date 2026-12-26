package com.fundguard.domain.vo;

import java.util.List;

public record LedgerReconcileVO(boolean consistent, int totalLedgers, int checkedContracts, List<String> issues) {}
