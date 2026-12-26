package com.fundguard.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fundguard.domain.enums.OutboxStatus;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/** 本地事务发件箱，记录投递状态与退避时间。 */
@Getter
@Setter
@TableName("outbox_event")
public class OutboxEvent {

    /** 发件箱主键。 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 事件唯一标识，重投时保持不变。 */
    private String eventId;

    /** 事件所属业务对象类型。 */
    private String aggregateType;

    /** 业务对象标识。 */
    private String aggregateId;

    /** 事件名称。 */
    private String eventType;

    /** 事件内容，使用 JSON 文本便于跨库迁移。 */
    private String payload;

    /** 投递状态。 */
    private OutboxStatus status;

    /** 已重试次数。 */
    private Integer retryCount;

    /** 下次允许投递时间。 */
    private LocalDateTime nextRetryAt;

    /** 最近一次失败摘要。 */
    private String lastError;

    /** 事件创建时间。 */
    private LocalDateTime createdAt;

    /** 投递成功时间。 */
    private LocalDateTime sentAt;
}
