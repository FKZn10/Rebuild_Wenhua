package com.fundguard.cache;

import com.fundguard.common.api.PageResult;
import com.fundguard.domain.vo.ProjectSummaryVO;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Duration;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Supplier;

public interface FundCachePort {
    PageResult<ProjectSummaryVO> firstPage(int size, Supplier<PageResult<ProjectSummaryVO>> loader);

    void invalidate();

    default void invalidateAfterCommit() {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                invalidate();
            }
        });
    }

    static Duration ttl() {
        return Duration.ofSeconds(ThreadLocalRandom.current().nextLong(60, 76));
    }
}
