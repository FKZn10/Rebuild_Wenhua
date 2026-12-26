package com.fundguard.construction.vo;

import com.fundguard.construction.entity.SitePermitApply;

import java.time.LocalDate;
import java.time.LocalDateTime;

public record SitePermitVO(
        Long id,
        String permitNo,
        Long projectId,
        String projectName,
        Long contractId,
        String contractNo,
        String permitType,
        String applyUnit,
        String location,
        String hazardLevel,
        LocalDate planStart,
        LocalDate planEnd,
        String leaderName,
        String leaderPhone,
        String content,
        String status,
        Long wfInstanceId,
        String applicant,
        LocalDateTime createdAt
) {
    public static SitePermitVO from(SitePermitApply p, String projectName, String contractNo) {
        return new SitePermitVO(
                p.getId(),
                p.getPermitNo(),
                p.getProjectId(),
                projectName,
                p.getContractId(),
                contractNo,
                p.getPermitType(),
                p.getApplyUnit(),
                p.getLocation(),
                p.getHazardLevel(),
                p.getPlanStart(),
                p.getPlanEnd(),
                p.getLeaderName(),
                p.getLeaderPhone(),
                p.getContent(),
                p.getStatus(),
                p.getWfInstanceId(),
                p.getApplicant(),
                p.getCreatedAt()
        );
    }
}
