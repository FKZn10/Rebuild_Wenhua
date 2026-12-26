package com.fundguard;

import com.fundguard.domain.enums.LedgerBizType;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationInfo;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("local")
@Transactional // 每个用例结束后回滚，包括约束失效时意外写入的数据。
class SchemaAndSeedIntegrityTest {

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private Flyway flyway;
    @Autowired
    private MockMvc mvc;

    @Test
    void flywayCreatesAllEightBusinessTables() {
        flyway.validate();
        assertThat(flyway.info().applied()).extracting(MigrationInfo::getScript)
                .contains("V1__init_schema.sql", "V2__seed_demo_data.sql");

        for (String table : List.of("project_info", "counterparty", "contract_info", "contract_change",
                "payment_apply", "fund_ledger", "approval_record", "outbox_event")) {
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Long.class))
                    .as("%s 应已建表并写入示例数据", table).isPositive();
        }
    }

    @Test
    void contractsRespectChangeTotalsAndBalanceLimits() {
        assertThat(jdbc.queryForList("""
                SELECT contract_no FROM contract_info
                WHERE current_amount <> original_amount + change_amount
                   OR paid_amount + frozen_amount > current_amount
                """, String.class)).isEmpty();
    }

    @Test
    void projectTotalsExcludeDraftsAndIncludeProjectsWithNoSignedContracts() {
        // 状态条件放在 JOIN 中，否则只有草稿的项目会被 WHERE 整行过滤。
        assertThat(jdbc.queryForList("""
                SELECT p.project_code FROM project_info p
                LEFT JOIN contract_info c ON c.project_id = p.id AND c.status <> 'DRAFT'
                GROUP BY p.id, p.project_code, p.contracted_amount, p.paid_amount
                HAVING p.contracted_amount <> COALESCE(SUM(c.current_amount), 0)
                    OR p.paid_amount <> COALESCE(SUM(c.paid_amount), 0)
                """, String.class)).isEmpty();
    }

    @Test
    void ledgerReplaysFromZeroToEachSignedContractBalance() {
        Map<Long, Balance> balances = new HashMap<>();
        jdbc.query("""
                SELECT * FROM fund_ledger ORDER BY contract_id, created_at, id
                """, row -> {
            long contractId = row.getLong("contract_id");
            String ledgerNo = row.getString("ledger_no");
            Balance before = Balance.read(row, "before_");
            Balance after = Balance.read(row, "after_");
            before.assertMatches(balances.getOrDefault(contractId, Balance.ZERO), ledgerNo + " 期初");
            var action = LedgerBizType.valueOf(row.getString("biz_type"));
            after.assertMatches(before.apply(action, row.getBigDecimal("delta_amount")), ledgerNo + " 期末");
            balances.put(contractId, after);
        });

        assertThat(balances).isNotEmpty();
        jdbc.query("""
                SELECT id, contract_no, frozen_amount, paid_amount,
                       current_amount - paid_amount - frozen_amount AS available
                FROM contract_info WHERE status <> 'DRAFT'
                """, row -> {
            String contractNo = row.getString("contract_no");
            Balance last = balances.remove(row.getLong("id"));
            assertThat(last).as("%s 应有资金流水", contractNo).isNotNull();
            last.assertMatches(new Balance(row.getBigDecimal("frozen_amount"),
                    row.getBigDecimal("paid_amount"), row.getBigDecimal("available")), contractNo);
        });
        assertThat(balances).as("流水不能挂在草稿或不存在的合同上").isEmpty();
    }

    /** 从业务动作独立推算下一笔余额，避免相邻两笔同时写错却能相互对上。 */
    private record Balance(BigDecimal frozen, BigDecimal paid, BigDecimal available) {
        static final Balance ZERO = new Balance(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);

        static Balance read(ResultSet row, String prefix) throws SQLException {
            return new Balance(row.getBigDecimal(prefix + "frozen"), row.getBigDecimal(prefix + "paid"),
                    row.getBigDecimal(prefix + "available"));
        }

        Balance apply(LedgerBizType action, BigDecimal amount) {
            return switch (action) {
                case CONTRACT_SIGN, CHANGE_APPROVE -> new Balance(frozen, paid, available.add(amount));
                case PAY_FREEZE -> new Balance(frozen.add(amount), paid, available.subtract(amount));
                case PAY_UNFREEZE -> new Balance(frozen.subtract(amount), paid, available.add(amount));
                case PAY_APPROVE -> {
                    assertThat(amount).as("审批通过不移款").isZero();
                    yield this;
                }
                case PAY_SETTLE -> new Balance(frozen.subtract(amount), paid.add(amount), available);
            };
        }

        void assertMatches(Balance expected, String label) {
            assertThat(frozen).as("%s 冻结", label).isEqualByComparingTo(expected.frozen);
            assertThat(paid).as("%s 实付", label).isEqualByComparingTo(expected.paid);
            assertThat(available).as("%s 可用", label).isEqualByComparingTo(expected.available);
        }
    }

    @Test
    void rejectsDuplicateContractNumber() {
        assertThatThrownBy(() -> jdbc.update("UPDATE contract_info SET contract_no = 'HT-2026-001' WHERE id = 2"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void rejectsDuplicatePaymentIdempotencyKey() {
        assertThatThrownBy(() -> jdbc.update("UPDATE payment_apply SET idempotency_key = 'road-progress-01' WHERE id = 2"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void rejectsOverdrawnContract() {
        assertCheckViolation("ck_contract_balance",
                "UPDATE contract_info SET paid_amount = current_amount - frozen_amount + 0.01 WHERE id = 1");
    }

    @Test
    void rejectsIncorrectContractTotal() {
        assertCheckViolation("ck_contract_total",
                "UPDATE contract_info SET current_amount = current_amount + 0.01 WHERE id = 1");
    }

    @ParameterizedTest
    @ValueSource(strings = {"0.00", "-0.01"})
    void rejectsNonPositivePayment(String amount) {
        assertCheckViolation("ck_payment_amount",
                "UPDATE payment_apply SET apply_amount = ? WHERE id = 1", new BigDecimal(amount));
    }

    @Test
    void rejectsInconsistentChangeSnapshot() {
        assertCheckViolation("ck_change_snapshot",
                "UPDATE contract_change SET after_amount = after_amount + 0.01 WHERE id = 1");
    }

    // 两种驱动对 CHECK 的 SQLState 分类不同，核对底层异常中的约束名以排除语法错误等误报。
    private void assertCheckViolation(String constraint, String sql, Object... params) {
        assertThatThrownBy(() -> jdbc.update(sql, params))
                .isInstanceOf(DataAccessException.class)
                .rootCause().isInstanceOf(SQLException.class)
                .hasMessageContaining(constraint);
    }

    @Test
    void generatedIdsFollowExplicitSeedIds() {
        // 先取各表的最大主键。回滚不保证收回序号，只要求新主键超过已有范围。
        long projectMax = jdbc.queryForObject("SELECT MAX(id) FROM project_info", Long.class);
        long contractMax = jdbc.queryForObject("SELECT MAX(id) FROM contract_info", Long.class);
        long paymentMax = jdbc.queryForObject("SELECT MAX(id) FROM payment_apply", Long.class);

        jdbc.update("""
                INSERT INTO project_info (project_code, project_name, budget_amount, manager_name)
                VALUES ('XM-TEST', '自增测试项目', 1000, '测试人')
                """);
        long projectId = jdbc.queryForObject("SELECT id FROM project_info WHERE project_code = 'XM-TEST'", Long.class);
        assertThat(projectId).isGreaterThan(projectMax);

        jdbc.update("""
                INSERT INTO contract_info (contract_no, contract_name, project_id, counterparty_id,
                                           original_amount, current_amount, created_by)
                VALUES ('HT-TEST', '自增测试合同', ?, 1, 500, 500, '测试人')
                """, projectId);
        long contractId = jdbc.queryForObject("SELECT id FROM contract_info WHERE contract_no = 'HT-TEST'", Long.class);
        assertThat(contractId).isGreaterThan(contractMax);

        jdbc.update("""
                INSERT INTO payment_apply (apply_no, idempotency_key, contract_id, project_id, counterparty_id,
                                           pay_stage, apply_amount, applicant)
                VALUES ('FK-TEST', 'test-new-key', ?, ?, 1, 'PROGRESS', 10, '测试人')
                """, contractId, projectId);
        long paymentId = jdbc.queryForObject("SELECT id FROM payment_apply WHERE apply_no = 'FK-TEST'", Long.class);
        assertThat(paymentId).isGreaterThan(paymentMax);
    }

    @Test
    void healthReportsEightTables() throws Exception {
        mvc.perform(get("/api/v1/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.status").value("UP"))
                .andExpect(jsonPath("$.data.tableCount").value(8));
    }

    @Test
    void openApiDescribesHealthEndpoint() throws Exception {
        mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.openapi").isNotEmpty())
                .andExpect(jsonPath("$.paths['/api/v1/health'].get").exists());
    }
}
