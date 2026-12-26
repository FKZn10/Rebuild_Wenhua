package com.fundguard.construction.vo;

import com.fundguard.construction.entity.CompletionAcceptance;

import java.time.LocalDate;
import java.time.LocalDateTime;

public record CompletionAcceptanceVO(
        Long id,
        String acceptanceNo,
        Long projectId,
        String projectName,
        Long contractId,
        String contractNo,
        String contractName,
        Long repairId,
        LocalDate acceptanceDate,
        String scopeSummary,
        String rectifications,
        String conclusion,
        Integer hazardClosed,
        String status,
        Long wfInstanceId,
        String applicant,
        LocalDateTime createdAt
) {
    public static CompletionAcceptanceVO from(CompletionAcceptance a, String projectName,
                                              String contractNo, String contractName) {
        return new CompletionAcceptanceVO(
                a.getId(),
                a.getAcceptanceNo(),
                a.getProjectId(),
                projectName,
                a.getContractId(),
                contractNo,
                contractName,
                a.getRepairId(),
                a.getAcceptanceDate(),
                a.getScopeSummary(),
                a.getRectifications(),
                a.getConclusion(),
                a.getHazardClosed(),
                a.getStatus(),
                a.getWfInstanceId(),
                a.getApplicant(),
                a.getCreatedAt()
        );
    }
}
