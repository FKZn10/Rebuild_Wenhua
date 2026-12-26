package com.fundguard.controller;

import com.fundguard.common.api.CommonResponse;
import com.fundguard.common.api.PageResult;
import com.fundguard.common.auth.AllowedRoles;
import com.fundguard.domain.dto.Requests.*;
import com.fundguard.domain.enums.PayStage;
import com.fundguard.domain.enums.PaymentStatus;
import com.fundguard.domain.vo.PaymentApplyVO;
import com.fundguard.domain.vo.PaymentDetailVO;
import com.fundguard.service.AccountQueryService;
import com.fundguard.service.PaymentApplyService;
import com.fundguard.service.PaymentSubmissionGuard;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import static com.fundguard.domain.enums.Role.*;

@RestController
@RequestMapping("/api/v1/payments")
@RequiredArgsConstructor
public class PaymentApplyController {
    private final AccountQueryService queries;
    private final PaymentApplyService service;
    private final PaymentSubmissionGuard submissions;

    @GetMapping
    public CommonResponse<PageResult<PaymentApplyVO>> list(
            @RequestParam(defaultValue = "1") @Positive int page,
            @RequestParam(defaultValue = "20") @Positive int size,
            @RequestParam(required = false) Long projectId,
            @RequestParam(required = false) Long contractId,
            @RequestParam(required = false) String contractNo,
            @RequestParam(required = false) PayStage payStage,
            @RequestParam(required = false) PaymentStatus status,
            @RequestParam(required = false) String invoiceNo,
            @RequestParam(required = false) String applicant) {
        return CommonResponse.ok(queries.payments(page, size, projectId, contractId, contractNo,
                payStage, status, invoiceNo, applicant));
    }

    @GetMapping("/{id}")
    public CommonResponse<PaymentDetailVO> detail(@PathVariable long id) {
        return CommonResponse.ok(queries.paymentDetail(id));
    }

    @PostMapping
    @AllowedRoles({ADMIN, OPERATOR})
    public CommonResponse<PaymentApplyVO> submit(@Valid @RequestBody SubmitPayment request) {
        return CommonResponse.ok(submissions.submit(request));
    }

    @PostMapping("/{id}/assess")
    @AllowedRoles({ADMIN, AUDIT})
    public CommonResponse<PaymentApplyVO> assess(@PathVariable long id,
            @Valid @RequestBody AssessPayment request) {
        return CommonResponse.ok(service.assess(id, request));
    }

    @PostMapping("/{id}/approve")
    @AllowedRoles(ADMIN)
    public CommonResponse<PaymentApplyVO> approve(@PathVariable long id,
            @Valid @RequestBody(required = false) ReviewPayment request) {
        return CommonResponse.ok(service.approve(id, request));
    }

    @PostMapping("/{id}/reject")
    @AllowedRoles(ADMIN)
    public CommonResponse<PaymentApplyVO> reject(@PathVariable long id,
            @Valid @RequestBody(required = false) ReviewPayment request) {
        return CommonResponse.ok(service.reject(id, request));
    }

    @PostMapping("/{id}/withdraw")
    @AllowedRoles({ADMIN, OPERATOR})
    public CommonResponse<PaymentApplyVO> withdraw(@PathVariable long id,
            @Valid @RequestBody(required = false) WithdrawPayment request) {
        return CommonResponse.ok(service.withdraw(id, request));
    }

    @PostMapping("/{id}/settle")
    @AllowedRoles({ADMIN, FINANCE})
    public CommonResponse<PaymentApplyVO> settle(@PathVariable long id,
            @Valid @RequestBody(required = false) SettlePayment request) {
        return CommonResponse.ok(service.settle(id, request));
    }

    @PostMapping("/{id}/cancel-approved")
    @AllowedRoles({ADMIN, FINANCE})
    public CommonResponse<PaymentApplyVO> cancelApproved(@PathVariable long id,
            @Valid @RequestBody(required = false) WithdrawPayment request) {
        return CommonResponse.ok(service.cancelApproved(id, request));
    }
}
