package com.fundguard.domain.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum Role {
    ADMIN("基建与后勤处"),
    OPERATOR("经办人（基建科）"),
    AUDIT("审计法务处"),
    FINANCE("计划财务处"),
    LEADER("分管校领导");

    private final String label;
}
