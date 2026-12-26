package com.fundguard.controller;

import com.fundguard.common.api.CommonResponse;
import com.fundguard.common.api.PageResult;
import com.fundguard.domain.enums.LedgerBizType;
import com.fundguard.domain.vo.FundLedgerVO;
import com.fundguard.domain.vo.LedgerReconcileVO;
import com.fundguard.service.AccountQueryService;
import com.fundguard.service.LedgerReconcileService;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/ledgers")
@RequiredArgsConstructor
public class FundLedgerController {
    private final AccountQueryService queries;
    private final LedgerReconcileService service;

    @GetMapping
    public CommonResponse<PageResult<FundLedgerVO>> list(
            @RequestParam(defaultValue = "1") @Positive int page,
            @RequestParam(defaultValue = "50") @Positive int size,
            @RequestParam(required = false) Long projectId,
            @RequestParam(required = false) Long contractId,
            @RequestParam(required = false) String contractNo,
            @RequestParam(required = false) LedgerBizType bizType) {
        return CommonResponse.ok(queries.ledgers(page, size, projectId, contractId, contractNo, bizType));
    }

    @GetMapping("/reconcile")
    public CommonResponse<LedgerReconcileVO> reconcile() {
        return CommonResponse.ok(service.reconcile());
    }
}
