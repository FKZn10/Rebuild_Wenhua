package com.fundguard.construction.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** 开工报审、动火及临水临电作业许可。 */
@Getter
@Setter
@TableName("site_permit_apply")
public class SitePermitApply {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String permitNo;

    private Long projectId;

    private Long contractId;

    private String permitType;

    private String applyUnit;

    private String location;

    private String hazardLevel;

    private LocalDate planStart;

    private LocalDate planEnd;

    private String leaderName;

    private String leaderPhone;

    private String content;

    private String status;

    private Long wfInstanceId;

    private String applicant;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
