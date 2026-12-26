package com.fundguard.domain.dto;

import com.fundguard.domain.enums.ChangeType;
import com.fundguard.domain.enums.PartyType;
import com.fundguard.domain.enums.PayStage;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** 只接收允许填写的字段，余额、状态、版本等始终由服务端维护。 */
public final class Requests {
    private Requests() {}

    public record Login(String username, String password) {}

    public record SubmitPayment(
            @NotNull @Positive Long contractId,
            @NotNull PayStage payStage,
            @NotNull @Positive @Digits(integer = 16, fraction = 2) BigDecimal applyAmount,
            @Size(max = 64) String invoiceNo,
            @Size(max = 500) String remark,
            @Size(max = 32) String fundSource,
            Integer isSettlement,
            Integer needAuditPush,
            Boolean startWorkflow,
            @NotBlank @Size(max = 64) String idempotencyKey,
            @Size(max = 64) String applicant) {}

    public record AssessPayment(
            @NotNull @Positive @Digits(integer = 16, fraction = 2) BigDecimal approvedAmount,
            @Size(max = 500) String deductReason,
            @Size(max = 64) String operator) {}

    public record ReviewPayment(@Size(max = 64) String approver, @Size(max = 500) String comment) {}

    public record WithdrawPayment(@Size(max = 64) String operator, @Size(max = 500) String comment) {}

    public record SettlePayment(@Size(max = 64) String operator, @Size(max = 64) String voucherNo,
                                @Size(max = 500) String comment) {}

    public record CreateProject(
            @Size(max = 32) String projectCode,
            @NotBlank @Size(max = 150) String projectName,
            @NotNull @PositiveOrZero @Digits(integer = 16, fraction = 2) BigDecimal budgetAmount,
            @NotBlank @Size(max = 64) String managerName,
            @Size(max = 32) String fundCode,
            @Size(max = 120) String fundName,
            @Min(2000) @Max(2100) Integer fundYear,
            @Size(max = 32) String fundSource,
            @Size(max = 64) String buildingName,
            @Positive Long repairId) {}

    public record CreateCounterparty(
            @NotBlank @Size(max = 18) String creditCode,
            @NotBlank @Size(max = 150) String companyName,
            @NotNull PartyType partyType,
            @Size(max = 128) String bankName,
            @Size(max = 64) String bankAccount,
            @Size(max = 64) String contactName,
            @Size(max = 32) String contactPhone) {}

    public record CreateContract(
            @Size(max = 32) String contractNo,
            @NotBlank @Size(max = 150) String contractName,
            @NotNull @Positive Long projectId,
            @NotNull @Positive Long counterpartyId,
            @Positive Long parentContractId,
            @Positive Long procurementId,
            Integer needAuditPush,
            @NotNull @Positive @Digits(integer = 16, fraction = 2) BigDecimal originalAmount,
            @NotNull @Positive @Max(100) @Digits(integer = 3, fraction = 2) BigDecimal maxPayRatio,
            LocalDate startDate, LocalDate endDate,
            @Size(max = 64) String createdBy) {}

    /** 未传的草稿字段保留原值。 */
    public record EditDraft(
            @Size(max = 150) String contractName,
            @Positive Long projectId, @Positive Long counterpartyId,
            @Positive @Digits(integer = 16, fraction = 2) BigDecimal originalAmount,
            @Positive @Max(100) @Digits(integer = 3, fraction = 2) BigDecimal maxPayRatio,
            LocalDate startDate, LocalDate endDate) {}

    public record ActivateContract(@Size(max = 64) String operator, LocalDate signDate) {}

    public record StartContractSign(@Size(max = 500) String comment, List<String> ccRoles) {}

    public record SubmitChange(
            @NotNull @Positive Long contractId,
            @NotNull ChangeType changeType,
            @NotNull @Digits(integer = 16, fraction = 2) BigDecimal changeAmount,
            @NotBlank @Size(max = 500) String reason,
            Integer isPriceVisa,
            Integer needAuditConfirm,
            Boolean startWorkflow,
            @Size(max = 64) String applicant) {}

    public record ReviewChange(@Size(max = 64) String approver, @Size(max = 500) String comment) {}

    public record CreateRepair(
            @NotBlank @Size(max = 150) String title,
            @NotBlank @Size(max = 64) String buildingName,
            @Size(max = 150) String locationDetail,
            @NotBlank @Size(max = 64) String reporterDept,
            @NotBlank @Size(max = 64) String reporterName,
            @Size(max = 32) String reporterPhone,
            @NotNull @PositiveOrZero @Digits(integer = 16, fraction = 2) BigDecimal estimatedAmount,
            @NotBlank @Size(max = 500) String description) {}

    public record TriageRepair(
            @NotBlank @Size(max = 24) String routeType,
            @Size(max = 500) String triageRemark,
            @Positive Long linkedContractId,
            @Size(max = 150) String projectName,
            @PositiveOrZero @Digits(integer = 16, fraction = 2) BigDecimal budgetAmount,
            @Size(max = 32) String fundCode,
            @Size(max = 120) String fundName,
            @Size(max = 32) String fundSource,
            @Size(max = 64) String managerName) {}

    public record CloseRepair(@Size(max = 500) String closeRemark) {}

    public record CreateProcurement(
            @NotNull @Positive Long projectId,
            @NotBlank @Size(max = 150) String title,
            @NotBlank @Size(max = 32) String procMethod,
            @NotNull @Positive Long winnerCounterpartyId,
            @NotNull @Positive @Digits(integer = 16, fraction = 2) BigDecimal dealAmount,
            @NotNull LocalDate dealDate,
            @Size(max = 120) String docRef,
            @Size(max = 500) String remark) {}

    public record CreateSettlement(
            @NotNull @Positive Long contractId,
            @Positive Long acceptanceId,
            @NotNull @Positive @Digits(integer = 16, fraction = 2) BigDecimal submittedAmount,
            @PositiveOrZero @Max(100) @Digits(integer = 3, fraction = 2) BigDecimal retentionRate,
            LocalDate retentionDueDate,
            Integer needAuditPush,
            Boolean startWorkflow) {}

    public record PushSettlementAudit(@Size(max = 500) String auditFeedback) {}

    public record ApproveSettlement(
            @Positive @Digits(integer = 16, fraction = 2) BigDecimal prelimAmount,
            @NotNull @Positive @Digits(integer = 16, fraction = 2) BigDecimal approvedAmount,
            @PositiveOrZero @Max(100) @Digits(integer = 3, fraction = 2) BigDecimal retentionRate,
            LocalDate retentionDueDate,
            @Size(max = 500) String auditFeedback) {}
}
