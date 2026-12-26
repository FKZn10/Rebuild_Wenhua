package com.fundguard.construction.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/** 校内施工入校审批与人员车辆报备。 */
@Getter
@Setter
@TableName("site_entry_apply")
public class SiteEntryApply {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String applyNo;

    private Long projectId;

    private Long contractId;

    private String contractorName;

    private String siteLeader;

    private String leaderPhone;

    private String workLocation;

    private String planPeriod;

    private String workSummary;

    private String workersJson;

    private String status;

    private Long wfInstanceId;

    private String applicant;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
