package com.fundguard.domain.vo;

public record OutboxDispatchResultVO(int scanned, int sent, int retried, int dead) {}
