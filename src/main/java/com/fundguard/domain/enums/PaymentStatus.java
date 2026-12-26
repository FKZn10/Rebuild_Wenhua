package com.fundguard.domain.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 付款申请状态。数据库使用枚举名，中文标签仅用于展示。 */
@Getter
@RequiredArgsConstructor
public enum PaymentStatus {
    DRAFT("草稿"),
    PENDING("待审批"),
    APPROVED("待财务付款"),
    PAID("已实付"),
    REJECTED("已驳回"),
    WITHDRAWN("已撤回");

    private final String label;
}
