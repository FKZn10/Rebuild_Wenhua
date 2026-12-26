package com.fundguard.controller;

import com.fundguard.common.api.CommonResponse;
import com.fundguard.common.auth.AllowedRoles;
import com.fundguard.domain.dto.Requests.ApproveSettlement;
import com.fundguard.domain.dto.Requests.CreateSettlement;
import com.fundguard.domain.dto.Requests.PushSettlementAudit;
import com.fundguard.domain.vo.ProjectSettlementVO;
import com.fundguard.service.SettlementService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

import static com.fundguard.domain.enums.Role.*;

@RestController
@RequestMapping("/api/v1/settlements")
@RequiredArgsConstructor
public class SettlementController {
    private final SettlementService service;

    @GetMapping
    public CommonResponse<List<ProjectSettlementVO>> list(
            @RequestParam(required = false) Integer year,
            @RequestParam(required = false) Long projectId,
            @RequestParam(required = false) Long contractId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String keyword) {
        return CommonResponse.ok(service.list(year, projectId, contractId, status, keyword));
    }

    @PostMapping
    @AllowedRoles({ADMIN, OPERATOR})
    public CommonResponse<ProjectSettlementVO> create(@Valid @RequestBody CreateSettlement request) {
        return CommonResponse.ok(service.create(request));
    }

    @PostMapping("/{id}/push-audit")
    @AllowedRoles({ADMIN, AUDIT, OPERATOR})
    public CommonResponse<ProjectSettlementVO> pushAudit(@PathVariable long id,
            @Valid @RequestBody(required = false) PushSettlementAudit request) {
        return CommonResponse.ok(service.pushAudit(id, request));
    }

    @PostMapping("/{id}/approve")
    @AllowedRoles({ADMIN, AUDIT, LEADER})
    public CommonResponse<ProjectSettlementVO> approve(@PathVariable long id,
            @Valid @RequestBody ApproveSettlement request) {
        return CommonResponse.ok(service.approve(id, request));
    }
}
