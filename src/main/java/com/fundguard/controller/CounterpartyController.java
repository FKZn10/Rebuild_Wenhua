package com.fundguard.controller;

import com.fundguard.common.api.CommonResponse;
import com.fundguard.common.auth.AllowedRoles;
import com.fundguard.domain.enums.Role;
import com.fundguard.common.api.PageResult;
import com.fundguard.domain.dto.Requests.CreateCounterparty;
import com.fundguard.domain.entity.Counterparty;
import com.fundguard.domain.enums.PartyType;
import com.fundguard.service.AccountQueryService;
import com.fundguard.service.RegistryService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/counterparties")
@RequiredArgsConstructor
public class CounterpartyController {
    private final AccountQueryService queries;
    private final RegistryService service;

    @GetMapping
    public CommonResponse<PageResult<Counterparty>> list(
            @RequestParam(defaultValue = "1") @Positive int page,
            @RequestParam(defaultValue = "50") @Positive int size,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) PartyType partyType) {
        return CommonResponse.ok(queries.counterparties(page, size, keyword, partyType));
    }

    @PostMapping
    @AllowedRoles({Role.ADMIN, Role.OPERATOR})
    public CommonResponse<Counterparty> createCounterparty(@Valid @RequestBody CreateCounterparty request) {
        return CommonResponse.ok(service.createCounterparty(request));
    }
}
