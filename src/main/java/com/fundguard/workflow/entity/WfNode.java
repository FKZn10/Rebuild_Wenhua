package com.fundguard.workflow.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** 流程节点与权限配置。 */
@Getter
@Setter
@TableName("wf_node")
public class WfNode {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long definitionId;

    private Integer stepOrder;

    private String nodeCode;

    private String nodeName;

    private String approvalMode;

    private String assigneeRoles;

    private BigDecimal minAmount;

    private BigDecimal maxAmount;

    private String editableFields;

    private Integer allowCoordination;

    private Integer allowReturn;

    private LocalDateTime createdAt;
}
