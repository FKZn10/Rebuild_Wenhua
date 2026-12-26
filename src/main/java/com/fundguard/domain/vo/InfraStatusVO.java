package com.fundguard.domain.vo;

public record InfraStatusVO(boolean redisEnabled, String redisMode, boolean mqEnabled, String mqMode,
                            long pendingOutboxCount, long sentOutboxCount, long deadOutboxCount) {}
