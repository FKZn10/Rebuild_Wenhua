package com.fundguard.cache;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fundguard.common.api.PageResult;
import com.fundguard.domain.vo.ProjectSummaryVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.util.function.Supplier;

@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "fundguard.redis", name = "enabled", havingValue = "true")
public class RedisFundCache implements FundCachePort {
    private static final String PREFIX = "fundguard:projects:first:";
    private static final String VERSION = PREFIX + "version";
    private static final TypeReference<PageResult<ProjectSummaryVO>> PAGE = new TypeReference<>() {};
    private final StringRedisTemplate redis;
    private final ObjectMapper json;

    @Override
    public PageResult<ProjectSummaryVO> firstPage(int size, Supplier<PageResult<ProjectSummaryVO>> loader) {
        String key;
        try {
            key = PREFIX + redis.opsForValue().get(VERSION) + ":" + size;
            String cached = redis.opsForValue().get(key);
            if (cached != null) return json.readValue(cached, PAGE);
        } catch (DataAccessException | JsonProcessingException e) {
            log.warn("项目汇总缓存读取失败，回源数据库", e);
            return loader.get();
        }
        var page = loader.get();
        try {
            redis.opsForValue().set(key, json.writeValueAsString(page), FundCachePort.ttl());
        } catch (DataAccessException | JsonProcessingException e) {
            log.warn("项目汇总缓存回填失败", e);
        }
        return page;
    }

    @Override
    public void invalidate() {
        try {
            // 切换所有页大小的版本，避免提交前开始的慢查询将旧值写回新版本。
            redis.opsForValue().increment(VERSION);
        } catch (DataAccessException e) {
            log.warn("项目汇总缓存失效失败，等待短 TTL 到期", e);
        }
    }
}
