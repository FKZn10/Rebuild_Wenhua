package com.fundguard.controller;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fundguard.common.api.CommonResponse;
import com.fundguard.common.api.PageResult;
import com.fundguard.common.auth.AllowedRoles;
import com.fundguard.common.auth.AuthContext;
import com.fundguard.domain.entity.OutboxEvent;
import com.fundguard.domain.enums.OutboxStatus;
import com.fundguard.domain.enums.Role;
import com.fundguard.domain.vo.InfraStatusVO;
import com.fundguard.domain.vo.OutboxDispatchResultVO;
import com.fundguard.mapper.OutboxEventMapper;
import com.fundguard.outbox.OutboxRelayService;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/outbox")
@RequiredArgsConstructor
public class OutboxController {
    private final OutboxEventMapper events;
    private final OutboxRelayService relay;

    @Value("${fundguard.redis.enabled:false}")
    private boolean redisEnabled;
    @Value("${fundguard.mq.enabled:false}")
    private boolean mqEnabled;

    @GetMapping
    public CommonResponse<PageResult<OutboxEvent>> list(
            @RequestParam(defaultValue = "1") @Positive int page,
            @RequestParam(defaultValue = "50") @Positive int size,
            @RequestParam(required = false) String eventType,
            @RequestParam(required = false) OutboxStatus status) {
        var result = events.selectPage(new Page<>(page, size), Wrappers.<OutboxEvent>lambdaQuery()
                .eq(eventType != null, OutboxEvent::getEventType, eventType)
                .eq(status != null, OutboxEvent::getStatus, status)
                .orderByDesc(OutboxEvent::getCreatedAt, OutboxEvent::getId));
        if (AuthContext.current().role() != Role.ADMIN) {
            result.getRecords().forEach(event -> {
                event.setPayload(null);
                event.setLastError(null);
            });
        }
        return CommonResponse.ok(new PageResult<>(result.getRecords(), result.getTotal()));
    }

    @GetMapping("/status")
    public CommonResponse<InfraStatusVO> status() {
        var counts = events.counts();
        return CommonResponse.ok(new InfraStatusVO(redisEnabled, redisEnabled ? "redis-7" : "local-fallback",
                mqEnabled, mqEnabled ? "rabbitmq-3" : "local-fallback", counts.pending(), counts.sent(), counts.dead()));
    }

    @PostMapping("/dispatch")
    @AllowedRoles(Role.ADMIN)
    public CommonResponse<OutboxDispatchResultVO> dispatch() {
        return CommonResponse.ok(relay.dispatchDueEvents());
    }
}
