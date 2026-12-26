package com.fundguard.controller;

import com.fundguard.common.api.CommonResponse;
import com.fundguard.common.auth.AllowedRoles;
import com.fundguard.domain.dto.Requests.CreateProcurement;
import com.fundguard.domain.vo.ProcurementVO;
import com.fundguard.service.ProcurementService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

import static com.fundguard.domain.enums.Role.ADMIN;
import static com.fundguard.domain.enums.Role.OPERATOR;

@RestController
@RequestMapping("/api/v1/procurements")
@RequiredArgsConstructor
public class ProcurementController {
    private final ProcurementService service;

    @GetMapping
    public CommonResponse<List<ProcurementVO>> list(
            @RequestParam(required = false) Long projectId,
            @RequestParam(required = false) String procMethod,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String keyword) {
        return CommonResponse.ok(service.list(projectId, procMethod, status, keyword));
    }

    @PostMapping
    @AllowedRoles({ADMIN, OPERATOR})
    public CommonResponse<ProcurementVO> create(@Valid @RequestBody CreateProcurement request) {
        return CommonResponse.ok(service.create(request));
    }
}
