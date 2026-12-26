package com.fundguard.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fundguard.domain.entity.OutboxEvent;
import com.fundguard.domain.enums.OutboxStatus;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

public interface OutboxEventMapper extends BaseMapper<OutboxEvent> {
    String DUE = "status IN ('NEW','RETRY') AND (next_retry_at IS NULL OR next_retry_at <= NOW())";

    @Select("SELECT id FROM outbox_event WHERE " + DUE + " ORDER BY created_at, id LIMIT 20")
    List<Long> dueIds();

    @Select("SELECT * FROM outbox_event WHERE id=#{id} AND " + DUE + " FOR UPDATE SKIP LOCKED")
    OutboxEvent lockDue(long id);

    @Update("""
            UPDATE outbox_event SET status='SENT', sent_at=NOW(), last_error=NULL, next_retry_at=NULL
            WHERE id=#{id}
            """)
    int markSent(long id);

    @Update("""
            UPDATE outbox_event SET status=#{status}, retry_count=retry_count+1, last_error=#{error},
              next_retry_at=CASE WHEN #{status}='DEAD' THEN NULL ELSE TIMESTAMPADD(SECOND, #{seconds}, NOW()) END
            WHERE id=#{id}
            """)
    int markFailed(long id, OutboxStatus status, String error, long seconds);

    record Counts(long pending, long sent, long dead) {}

    @Select("""
            SELECT COUNT(CASE WHEN status IN ('NEW','RETRY') THEN 1 END) AS pending,
                   COUNT(CASE WHEN status='SENT' THEN 1 END) AS sent,
                   COUNT(CASE WHEN status='DEAD' THEN 1 END) AS dead
            FROM outbox_event
            """)
    Counts counts();
}
