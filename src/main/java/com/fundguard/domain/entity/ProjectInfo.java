package com.fundguard.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.fundguard.domain.enums.ProjectStatus;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/** 工程项目与总预算。 */
@Getter
@Setter
@TableName("project_info")
public class ProjectInfo {

    /** 项目主键。 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 项目编码。 */
    private String projectCode;

    /** 工程名称。 */
    private String projectName;

    /** 项目总预算。 */
    private BigDecimal budgetAmount;

    /** 非草稿合同的生效金额合计。 */
    private BigDecimal contractedAmount;

    /** 项目累计实付，不含冻结。 */
    private BigDecimal paidAmount;

    /** 项目负责人。 */
    private String managerName;

    /** 项目状态。 */
    private ProjectStatus status;

    /** 经费编号。 */
    private String fundCode;

    /** 经费名称。 */
    private String fundName;

    /** 预算年度。 */
    private Integer fundYear;

    /** 资金来源：FISCAL 财政拨款 / SELF_FUNDED 学校自筹。 */
    private String fundSource;

    /** 所属校园楼栋。 */
    private String buildingName;

    /** 来源修缮申报单ID。 */
    private Long repairId;

    /** 项目汇总乐观锁版本，避免并发覆盖。 */
    @Version
    private Integer version;

    /** 创建时间。 */
    private LocalDateTime createdAt;

    /** 最后更新时间。 */
    private LocalDateTime updatedAt;

    /** 逻辑删除标记，0 正常，1 已删除。 */
    @TableLogic
    private Integer deleted;
}
