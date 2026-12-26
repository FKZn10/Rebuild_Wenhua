package com.fundguard.construction.controller;

import com.fundguard.common.api.CommonResponse;
import com.fundguard.common.auth.AllowedRoles;
import com.fundguard.construction.dto.SiteRequests.*;
import com.fundguard.construction.service.SiteOperationService;
import com.fundguard.construction.vo.CompletionAcceptanceVO;
import com.fundguard.construction.vo.SiteEntryVO;
import com.fundguard.construction.vo.SitePermitVO;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

import static com.fundguard.domain.enums.Role.ADMIN;
import static com.fundguard.domain.enums.Role.OPERATOR;

/** 施工过程管理接口（入校审批、施工许可、竣工联合验收与隐患销项）。 */
@RestController
@RequestMapping("/api/v1/site")
@RequiredArgsConstructor
public class SiteOperationController {

    private final SiteOperationService siteService;

    @GetMapping("/entries")
    public CommonResponse<List<SiteEntryVO>> entries(
            @RequestParam(required = false) Long projectId,
            @RequestParam(required = false) Long contractId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Long entryId,
            @RequestParam(defaultValue = "false") boolean unmask) {
        return CommonResponse.ok(siteService.entries(projectId, contractId, status, keyword, entryId, unmask));
    }

    @PostMapping("/entries")
    @AllowedRoles({ADMIN, OPERATOR})
    public CommonResponse<SiteEntryVO> createEntry(@Valid @RequestBody CreateSiteEntryRequest request) {
        return CommonResponse.ok(siteService.createEntry(request));
    }

    @GetMapping("/permits")
    public CommonResponse<List<SitePermitVO>> permits(
            @RequestParam(required = false) Long projectId,
            @RequestParam(required = false) String permitType,
            @RequestParam(required = false) String status) {
        return CommonResponse.ok(siteService.permits(projectId, permitType, status));
    }

    @PostMapping("/permits")
    @AllowedRoles({ADMIN, OPERATOR})
    public CommonResponse<SitePermitVO> createPermit(@Valid @RequestBody CreateSitePermitRequest request) {
        return CommonResponse.ok(siteService.createPermit(request));
    }

    @GetMapping("/acceptances")
    public CommonResponse<List<CompletionAcceptanceVO>> acceptances(
            @RequestParam(required = false) Long projectId,
            @RequestParam(required = false) Long contractId,
            @RequestParam(required = false) String status) {
        return CommonResponse.ok(siteService.acceptances(projectId, contractId, status));
    }

    @PostMapping("/acceptances")
    @AllowedRoles({ADMIN, OPERATOR})
    public CommonResponse<CompletionAcceptanceVO> createAcceptance(
            @Valid @RequestBody CreateAcceptanceRequest request) {
        return CommonResponse.ok(siteService.createAcceptance(request));
    }

    @PostMapping("/acceptances/{id}/close-hazard")
    @AllowedRoles({ADMIN, OPERATOR})
    public CommonResponse<CompletionAcceptanceVO> closeHazard(@PathVariable long id) {
        return CommonResponse.ok(siteService.closeHazard(id));
    }
}
