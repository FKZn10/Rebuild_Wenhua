package com.fundguard.domain.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 付款所处的履约阶段。数据库使用枚举名，中文标签仅用于展示。 */
@Getter
@RequiredArgsConstructor
public enum PayStage {
    ADVANCE("预付款"),
    PROGRESS("进度款"),
    SETTLEMENT("结算款"),
    RETENTION("质保金");

    private final String label;
}
