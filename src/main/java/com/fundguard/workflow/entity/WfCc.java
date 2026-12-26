package com.fundguard.workflow.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/** 流程抄送记录。 */
@Getter
@Setter
@TableName("wf_cc")
public class WfCc {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long instanceId;

    private String bizType;

    private String bizNo;

    private String title;

    private String senderName;

    private String receiverRole;

    private String receiverUserId;

    private String receiverName;

    private Integer readFlag;

    private LocalDateTime createdAt;

    private LocalDateTime readAt;
}
