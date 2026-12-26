package com.fundguard.controller;

import com.fundguard.common.api.CommonResponse;
import com.fundguard.common.api.PageResult;
import com.fundguard.common.auth.AllowedRoles;
import com.fundguard.domain.dto.Requests.ActivateContract;
import com.fundguard.domain.dto.Requests.CreateContract;
import com.fundguard.domain.dto.Requests.EditDraft;
import com.fundguard.domain.dto.Requests.StartContractSign;
import com.fundguard.domain.enums.ContractStatus;
import com.fundguard.domain.vo.ContractDetailVO;
import com.fundguard.domain.vo.ContractVO;
import com.fundguard.service.AccountQueryService;
import com.fundguard.service.ContractService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import static com.fundguard.domain.enums.Role.ADMIN;
import static com.fundguard.domain.enums.Role.OPERATOR;

@RestController
@RequestMapping("/api/v1/contracts")
@RequiredArgsConstructor
public class ContractController {
    private final AccountQueryService queries;
    private final ContractService service;

    @GetMapping
    public CommonResponse<PageResult<ContractVO>> list(
            @RequestParam(defaultValue = "1") @Positive int page,
            @RequestParam(defaultValue = "20") @Positive int size,
            @RequestParam(required = false) Long projectId,
            @RequestParam(required = false) Long counterpartyId,
            @RequestParam(required = false) String contractNo,
            @RequestParam(required = false) String contractName,
            @RequestParam(required = false) ContractStatus status) {
        return CommonResponse.ok(queries.contracts(page, size, projectId, counterpartyId, contractNo, contractName, status));
    }

    @GetMapping("/{id}")
    public CommonResponse<ContractDetailVO> detail(@PathVariable long id) {
        return CommonResponse.ok(queries.detail(id));
    }

    @PostMapping
    @AllowedRoles({ADMIN, OPERATOR})
    public CommonResponse<ContractVO> create(@Valid @RequestBody CreateContract request) {
        return CommonResponse.ok(service.create(request));
    }

    @PutMapping("/{id}")
    @AllowedRoles({ADMIN, OPERATOR})
    public CommonResponse<ContractVO> edit(@PathVariable long id,
            @Valid @RequestBody EditDraft request) {
        return CommonResponse.ok(service.edit(id, request));
    }

    @PostMapping("/{id}/activate")
    @AllowedRoles({ADMIN, OPERATOR})
    public CommonResponse<ContractVO> activate(@PathVariable long id,
            @Valid @RequestBody(required = false) ActivateContract request) {
        return CommonResponse.ok(service.activate(id, request));
    }

    @PostMapping("/{id}/start-sign")
    @AllowedRoles({ADMIN, OPERATOR})
    public CommonResponse<ContractVO> startSign(@PathVariable long id,
            @Valid @RequestBody(required = false) StartContractSign request) {
        return CommonResponse.ok(service.startSign(id, request));
    }
}
