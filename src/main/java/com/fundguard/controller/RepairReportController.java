package com.fundguard.controller;

import com.fundguard.common.api.CommonResponse;
import com.fundguard.common.auth.AllowedRoles;
import com.fundguard.domain.dto.Requests.CloseRepair;
import com.fundguard.domain.dto.Requests.CreateRepair;
import com.fundguard.domain.dto.Requests.TriageRepair;
import com.fundguard.domain.vo.RepairReportVO;
import com.fundguard.service.RepairReportService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

import static com.fundguard.domain.enums.Role.ADMIN;
import static com.fundguard.domain.enums.Role.OPERATOR;

@RestController
@RequestMapping("/api/v1/repairs")
@RequiredArgsConstructor
public class RepairReportController {
    private final RepairReportService service;

    @GetMapping
    public CommonResponse<List<RepairReportVO>> list(
            @RequestParam(required = false) String buildingName,
            @RequestParam(required = false) String routeType,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String keyword) {
        return CommonResponse.ok(service.list(buildingName, routeType, status, keyword));
    }

    @PostMapping
    public CommonResponse<RepairReportVO> create(@Valid @RequestBody CreateRepair request) {
        return CommonResponse.ok(service.create(request));
    }

    @PostMapping("/{id}/triage")
    @AllowedRoles({ADMIN, OPERATOR})
    public CommonResponse<RepairReportVO> triage(@PathVariable long id,
            @Valid @RequestBody TriageRepair request) {
        return CommonResponse.ok(service.triage(id, request));
    }

    @PostMapping("/{id}/close")
    @AllowedRoles({ADMIN, OPERATOR})
    public CommonResponse<RepairReportVO> close(@PathVariable long id,
            @Valid @RequestBody(required = false) CloseRepair request) {
        return CommonResponse.ok(service.close(id, request));
    }
}
