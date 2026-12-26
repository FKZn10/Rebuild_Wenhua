package com.fundguard.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fundguard.domain.enums.PartyType;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/** 施工、供货、监理及设计合作方。 */
@Getter
@Setter
@TableName("counterparty")
public class Counterparty {

    /** 合作方主键。 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 统一社会信用代码。 */
    private String creditCode;

    /** 企业全称。 */
    private String companyName;

    /** 合作方类别。 */
    private PartyType partyType;

    /** 开户行。 */
    private String bankName;

    /** 银行账号，按文本保留前导零。 */
    private String bankAccount;

    /** 联系人。 */
    private String contactName;

    /** 联系电话。 */
    private String contactPhone;

    /** 合作方启用状态。 */
    private String status;

    /** 创建时间。 */
    private LocalDateTime createdAt;

    /** 最后更新时间。 */
    private LocalDateTime updatedAt;

    /** 逻辑删除标记，0 正常，1 已删除。 */
    @TableLogic
    private Integer deleted;
}
