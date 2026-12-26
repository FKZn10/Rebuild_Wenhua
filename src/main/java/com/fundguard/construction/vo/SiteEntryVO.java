package com.fundguard.construction.vo;

import com.fundguard.construction.entity.SiteEntryApply;

import java.time.LocalDateTime;
import java.util.List;

public record SiteEntryVO(
        Long id,
        String applyNo,
        Long projectId,
        String projectName,
        Long contractId,
        String contractNo,
        String contractorName,
        String siteLeader,
        String leaderPhone,
        String workLocation,
        String planPeriod,
        String workSummary,
        List<SiteWorkerItem> workers,
        String status,
        Long wfInstanceId,
        String applicant,
        LocalDateTime createdAt
) {
    public static SiteEntryVO from(SiteEntryApply e, String projectName, String contractNo,
                                   List<SiteWorkerItem> workers) {
        return new SiteEntryVO(
                e.getId(),
                e.getApplyNo(),
                e.getProjectId(),
                projectName,
                e.getContractId(),
                contractNo,
                e.getContractorName(),
                e.getSiteLeader(),
                e.getLeaderPhone(),
                e.getWorkLocation(),
                e.getPlanPeriod(),
                e.getWorkSummary(),
                workers,
                e.getStatus(),
                e.getWfInstanceId(),
                e.getApplicant(),
                e.getCreatedAt()
        );
    }
}
