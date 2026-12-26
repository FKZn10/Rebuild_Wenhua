package com.fundguard.domain.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 轨迹中记录的操作。数据库使用枚举名，中文标签仅用于展示。 */
@Getter
@RequiredArgsConstructor
public enum ApprovalAction {
    SUBMIT("提交"),
    APPROVE("通过"),
    REJECT("驳回"),
    WITHDRAW("撤回"),
    PAY("付款"),
    RETURN("退回"),
    COMMUNICATE("发起沟通"),
    FEEDBACK("沟通反馈"),
    VOID("作废");

    private final String label;
}
