package com.fundguard.cache;

import com.fundguard.common.api.PageResult;
import com.fundguard.domain.vo.ProjectSummaryVO;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

@Component
@ConditionalOnProperty(prefix = "fundguard.redis", name = "enabled", havingValue = "false", matchIfMissing = true)
public class LocalFundCache implements FundCachePort {
    private record Entry(PageResult<ProjectSummaryVO> page, long expiresAt) {}
    private volatile ConcurrentHashMap<Integer, Entry> pages = new ConcurrentHashMap<>();

    @Override
    public PageResult<ProjectSummaryVO> firstPage(int size, Supplier<PageResult<ProjectSummaryVO>> loader) {
        return pages.compute(size, (key, entry) -> {
            if (entry != null && System.nanoTime() - entry.expiresAt() < 0) return entry;
            return new Entry(loader.get(), System.nanoTime() + FundCachePort.ttl().toNanos());
        }).page();
    }

    @Override
    public void invalidate() {
        // 已在回源的旧请求只能写入旧表。
        pages = new ConcurrentHashMap<>();
    }
}
