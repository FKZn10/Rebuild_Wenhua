package com.fundguard.domain.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 发件箱投递状态。数据库使用枚举名，中文标签仅用于展示。 */
@Getter
@RequiredArgsConstructor
public enum OutboxStatus {
    NEW("待投递"),
    SENT("已发送"),
    RETRY("等待重试"),
    DEAD("重试耗尽"),
    FAILED("投递失败");

    private final String label;
}
