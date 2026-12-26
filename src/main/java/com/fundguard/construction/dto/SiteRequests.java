package com.fundguard.construction.dto;

import com.fundguard.construction.vo.SiteWorkerItem;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.util.List;

/** 施工过程管理请求参数定义。 */
public final class SiteRequests {
    private SiteRequests() {}

    public record CreateSiteEntryRequest(
            @NotNull Long projectId,
            @NotNull Long contractId,
            @NotBlank @Size(max = 150) String contractorName,
            @NotBlank @Size(max = 64) String siteLeader,
            @NotBlank @Size(max = 32) String leaderPhone,
            @NotBlank @Size(max = 120) String workLocation,
            @NotBlank @Size(max = 80) String planPeriod,
            @NotBlank @Size(max = 500) String workSummary,
            @NotEmpty @Valid List<@NotNull SiteWorkerItem> workers
    ) {}

    public record CreateSitePermitRequest(
            @NotNull Long projectId,
            @NotNull Long contractId,
            @NotBlank @Size(max = 24) String permitType,
            @NotBlank @Size(max = 150) String applyUnit,
            @NotBlank @Size(max = 120) String location,
            @Size(max = 32) String hazardLevel,
            @NotNull LocalDate planStart,
            LocalDate planEnd,
            @NotBlank @Size(max = 64) String leaderName,
            @NotBlank @Size(max = 32) String leaderPhone,
            @NotBlank @Size(max = 500) String content
    ) {}

    public record CreateAcceptanceRequest(
            @NotNull Long projectId,
            @NotNull Long contractId,
            Long repairId,
            @NotNull LocalDate acceptanceDate,
            @NotBlank @Size(max = 500) String scopeSummary,
            @Size(max = 500) String rectifications
    ) {}
}
