package com.fundguard.controller;

import com.fundguard.common.api.CommonResponse;
import com.fundguard.common.api.PageResult;
import com.fundguard.common.auth.AllowedRoles;
import com.fundguard.domain.dto.Requests.ReviewChange;
import com.fundguard.domain.dto.Requests.SubmitChange;
import com.fundguard.domain.enums.ChangeStatus;
import com.fundguard.domain.vo.ContractChangeVO;
import com.fundguard.service.AccountQueryService;
import com.fundguard.service.ContractChangeService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import static com.fundguard.domain.enums.Role.ADMIN;
import static com.fundguard.domain.enums.Role.OPERATOR;

@RestController
@RequestMapping("/api/v1/contract-changes")
@RequiredArgsConstructor
public class ContractChangeController {
    private final AccountQueryService queries;
    private final ContractChangeService service;

    @GetMapping
    public CommonResponse<PageResult<ContractChangeVO>> list(
            @RequestParam(defaultValue = "1") @Positive int page,
            @RequestParam(defaultValue = "20") @Positive int size,
            @RequestParam(required = false) Long contractId,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) ChangeStatus status) {
        return CommonResponse.ok(queries.changes(page, size, contractId, keyword, status));
    }

    @PostMapping
    @AllowedRoles({ADMIN, OPERATOR})
    public CommonResponse<ContractChangeVO> submit(@Valid @RequestBody SubmitChange request) {
        return CommonResponse.ok(service.submit(request));
    }

    @PostMapping("/{id}/approve")
    @AllowedRoles(ADMIN)
    public CommonResponse<ContractChangeVO> approve(@PathVariable long id,
            @Valid @RequestBody(required = false) ReviewChange request) {
        return CommonResponse.ok(service.approve(id, request));
    }

    @PostMapping("/{id}/reject")
    @AllowedRoles(ADMIN)
    public CommonResponse<ContractChangeVO> reject(@PathVariable long id,
            @Valid @RequestBody(required = false) ReviewChange request) {
        return CommonResponse.ok(service.reject(id, request));
    }
}
