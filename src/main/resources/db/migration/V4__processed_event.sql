CREATE TABLE processed_event (
    id BIGINT AUTO_INCREMENT PRIMARY KEY COMMENT '主键',
    event_id VARCHAR(64) NOT NULL COMMENT '已消费事件唯一ID',
    event_type VARCHAR(60) NOT NULL COMMENT '事件类型',
    consumer_name VARCHAR(64) NOT NULL COMMENT '消费者标识',
    processed_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '消费完成时间',
    CONSTRAINT uk_processed_event_id UNIQUE (event_id)
) COMMENT '消息消费幂等去重表';
