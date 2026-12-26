package com.fundguard.domain.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 合同状态。数据库使用枚举名，中文标签仅用于展示。 */
@Getter
@RequiredArgsConstructor
public enum ContractStatus {
    DRAFT("草稿"),
    ACTIVE("履约中"),
    COMPLETED("已履约"),
    TERMINATED("已终止");

    private final String label;
}
