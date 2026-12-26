package com.fundguard.domain.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 合作方类别。数据库使用枚举名，中文标签仅用于展示。 */
@Getter
@RequiredArgsConstructor
public enum PartyType {
    CONTRACTOR("施工承包商"),
    SUPPLIER("供应商"),
    SUPERVISOR("监理单位"),
    DESIGN("设计单位");

    private final String label;
}
