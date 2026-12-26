package com.fundguard.common.web;

import com.fundguard.common.api.CommonResponse;
import io.swagger.v3.oas.annotations.Operation;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Set;

@RestController
public class HealthController {

    // 只统计当前库下的业务表，排除 Flyway 的历史表和数据库系统表。
    private static final Set<String> BUSINESS_TABLES = Set.of(
            "project_info", "counterparty", "contract_info", "contract_change",
            "payment_apply", "fund_ledger", "approval_record", "outbox_event");

    private final JdbcTemplate jdbc;
    private final String service;

    public HealthController(JdbcTemplate jdbc, @Value("${spring.application.name}") String service) {
        this.jdbc = jdbc;
        this.service = service;
    }

    @Operation(summary = "检查数据库连接和阶段一业务表")
    @GetMapping("/api/v1/health")
    public CommonResponse<Health> health() {
        return jdbc.execute((ConnectionCallback<CommonResponse<Health>>) connection -> {
            var metadata = connection.getMetaData();
            int count = 0;
            try (var tables = metadata.getTables(connection.getCatalog(), connection.getSchema(),
                    "%", new String[]{"TABLE"})) {
                while (tables.next()) {
                    if (BUSINESS_TABLES.contains(tables.getString("TABLE_NAME"))) {
                        count++;
                    }
                }
            }
            String status = count == BUSINESS_TABLES.size() ? "UP" : "DEGRADED";
            return CommonResponse.ok(new Health(service, status, metadata.getDatabaseProductName(), count));
        });
    }

    public record Health(String service, String status, String database, int tableCount) {
    }
}
