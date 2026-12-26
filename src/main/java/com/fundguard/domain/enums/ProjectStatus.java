package com.fundguard.domain.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 项目状态。数据库使用枚举名，中文标签仅用于展示。 */
@Getter
@RequiredArgsConstructor
public enum ProjectStatus {
    ACTIVE("在建"),
    SUSPENDED("暂停"),
    COMPLETED("已完工");

    private final String label;
}
