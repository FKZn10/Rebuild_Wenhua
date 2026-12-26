package com.fundguard.workflow.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/** 临时沟通会签（待反馈/已反馈）。 */
@Getter
@Setter
@TableName("wf_coordination")
public class WfCoordination {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long instanceId;

    private Long parentTaskId;

    private String bizNo;

    private String title;

    private String requesterUserId;

    private String requesterName;

    private String targetRole;

    private String targetUserId;

    private String targetName;

    private String requestComment;

    private String feedbackComment;

    private String status;

    private LocalDateTime createdAt;

    private LocalDateTime repliedAt;
}
