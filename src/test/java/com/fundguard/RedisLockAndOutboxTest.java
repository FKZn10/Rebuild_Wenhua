package com.fundguard;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fundguard.cache.FundCachePort;
import com.fundguard.cache.RedisFundCache;
import com.fundguard.lock.DistributedLockPort;
import com.fundguard.lock.RedisLuaDistributedLock;
import com.fundguard.outbox.*;
import com.fundguard.service.AccountQueryService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:stage4;MODE=MySQL;DATABASE_TO_LOWER=TRUE;LOCK_TIMEOUT=10000"
})
@AutoConfigureMockMvc
@ActiveProfiles("local")
class RedisLockAndOutboxTest {
    private static final String OUTBOX = "/api/v1/outbox";
    private static final String SEED = "evt-payment-2026-004";
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate jdbc;
    @Autowired ApplicationContext context;
    @Autowired FundCachePort cache;
    @Autowired AccountQueryService queries;
    @Autowired DistributedLockPort locks;
    @Autowired PaymentEventConsumer consumer;
    @Autowired OutboxRelayService relay;
    @MockitoSpyBean LocalOutboxPublisher publisher;

    @BeforeEach
    void resetEvents() {
        cache.invalidate();
        jdbc.update("DELETE FROM processed_event");
        jdbc.update("DELETE FROM outbox_event WHERE event_id<>?", SEED);
        jdbc.update("""
                UPDATE outbox_event SET status='NEW', retry_count=0, next_retry_at=NULL,
                    sent_at=NULL, last_error=NULL WHERE event_id=?
                """, SEED);
    }

    @Test
    void firstPageHitsCacheAndActivationInvalidatesBothPageSizes() throws Exception {
        for (int size : List.of(20, 100)) {
            var before = queries.projects(1, size, null, null, null);
            var target = before.rows().stream()
                    .filter(p -> "XM-2026-002".equals(p.getProjectCode()))
                    .findFirst().orElseThrow();
            assertThat(target.getContractedAmount()).isZero();
            assertThat(queries.projects(1, size, null, null, null)).isSameAs(before);
        }
        assertThat(queries.projects(1, 20, "XM-2026-001", null, null).total()).isOne();
        ok(post("/api/v1/contracts/3/activate"));
        for (int size : List.of(20, 100)) {
            var fresh = ok(get("/api/v1/projects").param("size", String.valueOf(size)));
            var projectTwo = findProject(fresh, "XM-2026-002");
            assertThat(projectTwo.get("contractedAmount").decimalValue()).isEqualByComparingTo("3000000");
        }
    }

    @Test
    void paymentChangesInvalidateCachedFrozenAndPaidAmounts() throws Exception {
        var before = projectOne();
        var first = submit("withdraw");
        assertThat(projectOne().get("frozenAmount").decimalValue())
                .isEqualByComparingTo(before.get("frozenAmount").decimalValue().add(java.math.BigDecimal.TEN));
        ok(post("/api/v1/payments/" + first + "/withdraw"));
        assertThat(projectOne()).isEqualTo(before);
        var second = submit("reject");
        assertThat(projectOne()).isNotEqualTo(before);
        ok(post("/api/v1/payments/" + second + "/reject"));
        assertThat(projectOne()).isEqualTo(before);
        var third = submit("paid");
        ok(post("/api/v1/payments/" + third + "/approve"));
        assertThat(projectOne()).isNotEqualTo(before);
        ok(post("/api/v1/payments/" + third + "/settle"));
        var after = projectOne();
        assertThat(after.get("frozenAmount")).isEqualTo(before.get("frozenAmount"));
        assertThat(after.get("paidAmount").decimalValue())
                .isEqualByComparingTo(before.get("paidAmount").decimalValue().add(java.math.BigDecimal.TEN));
    }

    @Test
    void localLockOnlyReleasesForOwner() throws Exception {
        String key = "lock:payment:idem:exclusive";
        try (var other = Executors.newSingleThreadExecutor()) {
            assertThat(locks.tryLock(key, "A", 10000)).isTrue();
            assertThat(other.submit(() -> locks.tryLock(key, "B", 10000)).get()).isFalse();
            assertThat(locks.unlock(key, "B")).isFalse();
            assertThat(other.submit(() -> locks.tryLock(key, "B", 10000)).get()).isFalse();
            assertThat(locks.unlock(key, "A")).isTrue();
            assertThat(other.submit(() -> locks.tryLock(key, "B", 10000)).get()).isTrue();
            assertThat(locks.unlock(key, "A")).isFalse();
            assertThat(locks.unlock(key, "B")).isTrue();
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void redisUsesNxWithMillisecondLeaseAndAtomicCompareDelete() {
        var redis = mock(StringRedisTemplate.class);
        ValueOperations<String, String> values = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(values);
        var lock = new RedisLuaDistributedLock(redis);
        String key = "lock:payment:idem:demo";
        when(values.setIfAbsent(key, "owner", 1501L, TimeUnit.MILLISECONDS)).thenReturn(true, false);
        assertThat(lock.tryLock(key, "owner", 1501)).isTrue();
        assertThat(lock.tryLock(key, "owner", 1501)).isFalse();
        verify(values, times(2)).setIfAbsent(key, "owner", 1501L, TimeUnit.MILLISECONDS);
        when(redis.execute(any(RedisScript.class), eq(List.of(key)), eq("owner"))).thenReturn(1L);
        assertThat(lock.unlock(key, "owner")).isTrue();
        verify(redis).execute(argThat((RedisScript<Long> script) -> script.getScriptAsString()
                .replaceAll("\\s+", " ").trim().equals("if redis.call('get', KEYS[1]) == ARGV[1] then "
                        + "return redis.call('del', KEYS[1]) else return 0 end")), eq(List.of(key)), eq("owner"));
        verify(redis, never()).delete(key);
    }

    @Test
    @SuppressWarnings("unchecked")
    void redisCacheRoundTripsProjectAmountsAndDatesWithTtl() throws Exception {
        var redis = mock(StringRedisTemplate.class);
        ValueOperations<String, String> values = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(values);
        var backend = new RedisFundCache(redis, json);
        var page = queries.projects(1, 100, null, null, null);
        var stored = new AtomicReference<String>();
        when(values.get("fundguard:projects:first:version")).thenReturn("4");
        String key = "fundguard:projects:first:4:100";
        when(values.get(key)).thenAnswer(call -> stored.get());
        doAnswer(call -> {
            stored.set(call.getArgument(1));
            assertThat(call.<Duration>getArgument(2).toSeconds()).isBetween(60L, 75L);
            return null;
        }).when(values).set(eq(key), anyString(), any(Duration.class));
        backend.firstPage(100, () -> page);
        var hit = backend.firstPage(100, () -> { throw new AssertionError("缓存未命中"); });
        assertThat(json.writeValueAsString(hit)).isEqualTo(json.writeValueAsString(page));
        backend.invalidate();
        verify(values).increment("fundguard:projects:first:version");
    }

    @Test
    void localDispatchProcessesSeedAndNewSubmissionExactlyOnce() throws Exception {
        long paymentId = submit("new");
        String newId = jdbc.queryForObject("SELECT event_id FROM outbox_event WHERE aggregate_id=?",
                String.class, Long.toString(paymentId));
        var result = ok(post(OUTBOX + "/dispatch"));
        assertThat(result.toString()).isEqualToIgnoringWhitespace("""
                {"scanned":2,"sent":2,"retried":0,"dead":0}
                """);
        assertThat(jdbc.queryForList("""
                SELECT event_id FROM outbox_event WHERE status='SENT' AND sent_at IS NOT NULL
                    AND next_retry_at IS NULL AND last_error IS NULL
                """, String.class)).containsExactlyInAnyOrder(SEED, newId);
        jdbc.update("UPDATE outbox_event SET status='NEW' WHERE event_id=?", SEED);
        assertThat(ok(post(OUTBOX + "/dispatch")).get("sent").asInt()).isOne();
        assertThat(jdbc.queryForList("SELECT event_id FROM processed_event", String.class))
                .containsExactlyInAnyOrder(SEED, newId);
        assertThat(relay.dispatchDueEvents().scanned()).isZero();
    }

    @Test
    void failedPublicationBacksOffThenStopsAtDead() throws Exception {
        doThrow(new IllegalStateException("broker offline")).when(publisher).publish(any());
        for (int attempt = 1; attempt <= 3; attempt++) {
            jdbc.update("UPDATE outbox_event SET next_retry_at=NULL");
            var result = relay.dispatchDueEvents();
            boolean dead = attempt == 3;
            assertThat(result.scanned()).isOne();
            assertThat(result.retried()).isEqualTo(dead ? 0 : 1);
            assertThat(result.dead()).isEqualTo(dead ? 1 : 0);
            var row = ok(get(OUTBOX)).at("/rows/0");
            assertThat(row.get("status").asText()).isEqualTo(dead ? "DEAD" : "RETRY");
            assertThat(row.get("retryCount").asInt()).isEqualTo(attempt);
            assertThat(row.get("lastError").asText()).isEqualTo("broker offline");
            if (dead) {
                assertThat(row.get("nextRetryAt").isNull()).isTrue();
            } else {
                int seconds = jdbc.queryForObject("SELECT DATEDIFF(SECOND,NOW(),next_retry_at) FROM outbox_event",
                        Integer.class);
                assertThat(seconds).isBetween(attempt * 10 - 2, attempt * 10 + 1);
            }
            assertThat(relay.dispatchDueEvents().scanned()).isZero();
        }
        assertThat(ok(get(OUTBOX + "/status")).get("deadOutboxCount").asInt()).isOne();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM processed_event", Long.class)).isZero();
    }

    @Test
    void statusAndPagesReflectAllStatesWithoutExternalClientsOrPolling() throws Exception {
        assertThat(context.getBeansOfType(StringRedisTemplate.class)).isEmpty();
        assertThat(context.getBeansOfType(org.springframework.amqp.rabbit.core.RabbitTemplate.class)).isEmpty();
        assertThat(context.getBeansOfType(OutboxPoller.class)).isEmpty();
        submit("monitor");
        jdbc.update("UPDATE outbox_event SET status='RETRY', retry_count=1 WHERE event_id=?", SEED);
        var page = ok(get(OUTBOX).param("size", "1"));
        assertThat(page.get("total").asInt()).isEqualTo(2);
        assertThat(page.get("rows")).hasSize(1);
        assertThat(page.at("/rows/0/eventId").asText()).isNotEqualTo(SEED);
        assertThat(ok(get(OUTBOX).param("page", "2").param("size", "1")).at("/rows/0/eventId").asText())
                .isEqualTo(SEED);
        var filtered = ok(get(OUTBOX).param("status", "RETRY"));
        assertThat(filtered.get("total").asInt()).isOne();
        assertThat(filtered.at("/rows/0/eventId").asText()).isEqualTo(SEED);
        var status = ok(get(OUTBOX + "/status"));
        assertThat(status).isEqualTo(json.readTree("""
                {"redisEnabled":false,"redisMode":"local-fallback","mqEnabled":false,"mqMode":"local-fallback",
                 "pendingOutboxCount":2,"sentOutboxCount":0,"deadOutboxCount":0}
                """));
        ok(post(OUTBOX + "/dispatch"));
        var sent = ok(get(OUTBOX + "/status"));
        assertThat(sent.get("sentOutboxCount").asInt()).isEqualTo(2);
        assertThat(sent.get("pendingOutboxCount").asInt()).isZero();
    }

    @Test
    void concurrentDuplicateDeliveriesOnlyWriteOneAuditRecord() throws Exception {
        try (var pool = Executors.newFixedThreadPool(6)) {
            var tasks = java.util.stream.IntStream.range(0, 6).mapToObj(i -> pool.submit(() ->
                    consumer.handleEvent(SEED, "PAYMENT_SUBMITTED", "{\"applyNo\":\"FK-2026-004\"}"))).toList();
            for (var task : tasks) task.get(5, TimeUnit.SECONDS);
        }
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM processed_event", Long.class)).isOne();
    }

    @Test
    void malformedEventCanRetryWithoutRollingBackOtherDeliveries() throws Exception {
        submit("good");
        jdbc.update("UPDATE outbox_event SET payload='invalid' WHERE event_id=?", SEED);
        try {
            var result = relay.dispatchDueEvents();
            assertThat(result.sent()).isOne();
            assertThat(result.retried()).isOne();
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM processed_event", Long.class)).isOne();
        } finally {
            jdbc.update("UPDATE outbox_event SET payload=? WHERE event_id=?", "{\"applyNo\":\"FK-2026-004\"}", SEED);
        }
        jdbc.update("UPDATE outbox_event SET next_retry_at=NULL WHERE event_id=?", SEED);
        assertThat(relay.dispatchDueEvents().sent()).isOne();
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM outbox_event WHERE status='SENT' AND last_error IS NULL
                """, Long.class)).isEqualTo(2L);
    }

    @Test
    void dispatchIsLimitedToTwentyDueEvents() {
        for (int i = 0; i < 20; i++) {
            jdbc.update("""
                    INSERT INTO outbox_event(event_id,aggregate_type,aggregate_id,event_type,payload)
                    SELECT ?, aggregate_type,aggregate_id,event_type,payload FROM outbox_event WHERE event_id=?
                    """, "batch-" + i, SEED);
        }
        assertThat(relay.dispatchDueEvents().sent()).isEqualTo(20);
        assertThat(relay.dispatchDueEvents().sent()).isOne();
        assertThat(relay.dispatchDueEvents().scanned()).isZero();
    }

    private JsonNode projectOne() throws Exception {
        return findProject(ok(get("/api/v1/projects")), "XM-2026-001");
    }

    private JsonNode findProject(JsonNode page, String code) {
        for (JsonNode row : page.get("rows")) {
            if (code.equals(row.get("projectCode").asText())) {
                return row;
            }
        }
        throw new AssertionError("未在首页找到项目 " + code);
    }

    private long submit(String key) throws Exception {
        return ok(post("/api/v1/payments").content("""
                {"contractId":1,"idempotencyKey":"%s","payStage":"PROGRESS","applyAmount":10}
                """.formatted(key))).get("id").asLong();
    }

    private JsonNode ok(MockHttpServletRequestBuilder request) throws Exception {
        var response = mvc.perform(request.contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(200)).andReturn().getResponse();
        return json.readTree(response.getContentAsByteArray()).get("data");
    }
}
