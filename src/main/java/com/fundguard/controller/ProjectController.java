package com.fundguard.controller;

import com.fundguard.common.api.CommonResponse;
import com.fundguard.common.auth.AllowedRoles;
import com.fundguard.domain.enums.Role;
import com.fundguard.common.api.PageResult;
import com.fundguard.domain.dto.Requests.CreateProject;
import com.fundguard.domain.vo.BudgetDetailVO;
import com.fundguard.domain.vo.BudgetLedgerRowVO;
import com.fundguard.domain.vo.ProjectBoardVO;
import com.fundguard.domain.vo.ProjectSummaryVO;
import com.fundguard.service.AccountQueryService;
import com.fundguard.service.RegistryService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/projects")
@RequiredArgsConstructor
public class ProjectController {
    private final AccountQueryService queries;
    private final RegistryService service;

    @GetMapping
    public CommonResponse<PageResult<ProjectSummaryVO>> list(
            @RequestParam(defaultValue = "1") @Positive int page,
            @RequestParam(defaultValue = "20") @Positive int size,
            @RequestParam(required = false) String projectCode,
            @RequestParam(required = false) String projectName,
            @RequestParam(required = false) String managerName) {
        return CommonResponse.ok(queries.projects(page, size, projectCode, projectName, managerName));
    }

    @PostMapping
    @AllowedRoles({Role.ADMIN, Role.OPERATOR})
    public CommonResponse<ProjectSummaryVO> createProject(@Valid @RequestBody CreateProject request) {
        return CommonResponse.ok(service.createProject(request));
    }

    @GetMapping("/budget-ledger")
    public CommonResponse<List<BudgetLedgerRowVO>> budgetLedger(
            @RequestParam(required = false) Integer fundYear,
            @RequestParam(required = false) String fundSource,
            @RequestParam(required = false) String keyword) {
        return CommonResponse.ok(queries.budgetLedger(fundYear, fundSource, keyword));
    }

    @GetMapping("/{id}/budget-details")
    public CommonResponse<BudgetDetailVO> budgetDetails(@PathVariable long id) {
        return CommonResponse.ok(queries.budgetDetails(id));
    }

    @GetMapping("/{id}/board")
    public CommonResponse<ProjectBoardVO> board(@PathVariable long id) {
        return CommonResponse.ok(queries.projectBoard(id));
    }
}
