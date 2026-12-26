package com.fundguard.domain.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 合同调整的依据。数据库使用枚举名，中文标签仅用于展示。 */
@Getter
@RequiredArgsConstructor
public enum ChangeType {
    SUPPLEMENT("补充协议"),
    VISA("现场签证"),
    DEDUCT("核减"),
    SETTLEMENT_ADJ("结算调整");

    private final String label;
}
