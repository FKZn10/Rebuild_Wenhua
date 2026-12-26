package com.fundguard;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fundguard.common.auth.AuthContext;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;
import java.util.function.IntFunction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

// 各请求独立提交，使用独立内存库，避免已提交的付款影响阶段一、二的种子数据断言。
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:payment_stage3;MODE=MySQL;DATABASE_TO_LOWER=TRUE;LOCK_TIMEOUT=10000",
        "spring.datasource.hikari.maximum-pool-size=24"
})
@AutoConfigureMockMvc
@ActiveProfiles("local")
class PaymentConcurrencyAndStateMachineTest {
    private static final String PAYMENTS = "/api/v1/payments";
    private static final String CONTRACTS = "/api/v1/contracts";
    private static final String LOGIN = "/api/v1/auth/login";
    private static final String ME = "/api/v1/auth/me";

    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper json;
    @Autowired private JdbcTemplate jdbc;

    @Test
    void freezeApproveSettleAndReconcile() throws Exception {
        long contract = activeContract();
        BigDecimal before = projectPaid();
        var created = ok(submit(contract, "flow", "123.45", " FP-01 "));
        String path = PAYMENTS + "/" + created.get("id");
        String no = created.get("applyNo").asText();
        assertThat(no).matches("FK-\\d{4}-\\d{3,}");
        assertThat(created.get("status").asText()).isEqualTo("PENDING");
        assertThat(created.get("invoiceNo").asText()).isEqualTo("FP-01");
        balances(contract, "123.45", "0");

        var approved = ok(post(path + "/approve").content("""
                {"approver":"王工","comment":"同意"}
                """));
        assertThat(approved.get("status").asText()).isEqualTo("APPROVED");
        assertThat(approved.get("approver").asText()).isEqualTo("王工");
        assertThat(approved.get("approveRemark").asText()).isEqualTo("同意");
        assertThat(approved.get("approvedAt").isTextual()).isTrue();
        balances(contract, "123.45", "0");
        assertThat(projectPaid()).isEqualByComparingTo(before);

        var paid = ok(post(path + "/settle"));
        assertThat(paid.get("status").asText()).isEqualTo("PAID");
        assertThat(paid.get("paidAt").isTextual()).isTrue();
        assertThat(paid.get("voucherNo").asText()).matches("PZ-\\d{6}-\\d{3,}");
        balances(contract, "0", "123.45");
        assertThat(projectPaid().subtract(before)).isEqualByComparingTo("123.45");
        assertThat(ledgerTypes(no)).containsExactly("PAY_FREEZE", "PAY_APPROVE", "PAY_SETTLE");
        assertThat(jdbc.queryForObject("SELECT delta_amount FROM fund_ledger WHERE biz_no=? AND biz_type='PAY_APPROVE'",
                BigDecimal.class, no)).isZero();
        var detail = ok(get(path));
        assertThat(detail.get("payment")).isEqualTo(paid);
        var approvals = detail.get("approvals");
        assertThat(approvals.findValuesAsText("action")).containsExactly("PAY", "APPROVE", "SUBMIT");
        assertThat(approvals.findValuesAsText("fromStatus")).containsExactly("APPROVED", "PENDING", "DRAFT");
        assertThat(approvals.findValuesAsText("toStatus")).containsExactly("PAID", "APPROVED", "PENDING");
        assertThat(events(created)).containsExactly("PAYMENT_SUBMITTED", "PAYMENT_APPROVED", "PAYMENT_PAID");
        for (var payload : jdbc.queryForList("SELECT payload FROM outbox_event WHERE aggregate_id=?",
                String.class, created.get("id").asText())) {
            assertThat(json.readTree(payload).get("applyNo").asText()).isEqualTo(no);
        }
        reconcile();
    }

    @Test
    void rejectedInvoiceCanBeReused() throws Exception {
        long contract = activeContract();
        var first = ok(submit(contract, "reject", "100", "REUSE"));
        var rejected = ok(post(PAYMENTS + "/" + first.get("id") + "/reject"));
        assertThat(rejected.get("status").asText()).isEqualTo("REJECTED");
        balances(contract, "0", "0");
        assertThat(ledgerTypes(first.get("applyNo").asText())).containsExactly("PAY_FREEZE", "PAY_UNFREEZE");
        assertThat(events(first)).containsExactly("PAYMENT_SUBMITTED", "PAYMENT_REJECTED");
        ok(submit(contract, "reapply", "200", "REUSE"));
        balances(contract, "200", "0");
        reconcile();
    }

    @Test
    void withdrawRestoresBalanceAndReleasesInvoice() throws Exception {
        long contract = activeContract();
        var first = ok(submit(contract, "withdraw", "100", "WD"));
        String path = PAYMENTS + "/" + first.get("id");
        var result = ok(post(path + "/withdraw").content("""
                {"operator":"李工","comment":"重新填报"}
                """));
        assertThat(result.get("status").asText()).isEqualTo("WITHDRAWN");
        assertThat(ok(get(path)).at("/approvals/0/action").asText()).isEqualTo("WITHDRAW");
        assertThat(events(first)).containsExactly("PAYMENT_SUBMITTED");
        balances(contract, "0", "0");
        ok(submit(contract, "resubmit", "100", "WD"));
        reconcile();
    }

    @Test
    void retriesCompareAmountsNumericallyAndNeverPostTwice() throws Exception {
        long contract = activeContract();
        var first = ok(submit(contract, "retry", "100", "RETRY-1"));
        var second = ok(submit(contract, "retry", "100.00", "RETRY-1"));
        assertThat(second.get("applyNo")).isEqualTo(first.get("applyNo"));
        error(submit(contract, "retry", "100.01", ""), 40901);
        error(submit(1, "retry", "100", ""), 40901);
        assertThat(ledgerTypes(first.get("applyNo").asText())).containsExactly("PAY_FREEZE");
        assertThat(events(first)).containsExactly("PAYMENT_SUBMITTED");
        balances(contract, "100", "0");
    }

    @Test
    void invoiceIsOccupiedAcrossContractsUntilRejectedOrWithdrawn() throws Exception {
        long contract = activeContract();
        var first = ok(submit(contract, "invoice", "50", "UNIQUE"));
        String path = PAYMENTS + "/" + first.get("id");
        error(submit(1, "invoice2", "50", " UNIQUE "), 40901);
        ok(post(path + "/approve"));
        error(submit(contract, "invoice3", "50", "UNIQUE"), 40901);
        ok(post(path + "/settle"));
        error(submit(contract, "invoice4", "50", "UNIQUE"), 40901);
        balances(contract, "0", "50");
    }

    @Test
    void oneCentAboveCapIsRejectedEvenAfterSettlement() throws Exception {
        long contract = activeContract();
        error(submit(contract, "over", "800000.01", ""), 40905);
        var first = ok(submit(contract, "cap", "800000", ""));
        String path = PAYMENTS + "/" + first.get("id");
        ok(post(path + "/approve"));
        ok(post(path + "/settle"));
        error(submit(contract, "extra", "0.01", ""), 40905);
        balances(contract, "0", "800000");
    }

    @Test
    void invalidTransitionsDoNotMoveMoney() throws Exception {
        long contract = activeContract();
        String a = PAYMENTS + "/" + ok(submit(contract, "invalid1", "100", "")).get("id");
        error(post(a + "/settle"), 40904);
        ok(post(a + "/reject"));
        error(post(a + "/approve"), 40904);
        String b = PAYMENTS + "/" + ok(submit(contract, "invalid2", "100", "")).get("id");
        ok(post(b + "/approve"));
        ok(post(b + "/settle"));
        error(post(b + "/reject"), 40904);
        error(post(b + "/settle"), 40904);
        balances(contract, "0", "100");
        reconcile();
    }

    @Test
    void loginAndEnforceAllThreeRoles() throws Exception {
        String admin = login("admin", "ADMIN", "1001");
        String operator = login("operator", "OPERATOR", "1002");
        String finance = login("finance", "FINANCE", "1003");
        error(post(LOGIN).content("{\"username\":\"admin\",\"password\":\"wrong\"}"), 40101);
        error(get(ME), 40101);
        error(get(PAYMENTS).header("Authorization", admin + "x"), 40101);
        error(get(ME).header("Authorization", "Bearer invalid"), 40101);
        error(get(PAYMENTS).header("Authorization", "Basic invalid"), 40101);
        error(post(CONTRACTS).header("Authorization", finance), 40301);
        error(post("/api/v1/contract-changes").header("Authorization", finance), 40301);
        error(post("/api/v1/contract-changes/1/reject").header("Authorization", operator), 40301);
        error(post("/api/v1/contract-changes/1/approve").header("Authorization", finance), 40301);

        long contract = activeContract();
        error(submit(contract, "auth", "10", "").header("Authorization", finance), 40301);
        var created = ok(submit(contract, "auth", "10", "").header("Authorization", operator));
        assertThat(created.get("applicant").asText()).isEqualTo("林青（合同经办）");
        String path = PAYMENTS + "/" + created.get("id");
        error(post(path + "/withdraw").header("Authorization", finance), 40301);
        error(post(path + "/approve").header("Authorization", operator), 40301);
        error(post(path + "/approve").header("Authorization", finance), 40301);
        error(post(path + "/reject").header("Authorization", operator), 40301);
        ok(post(path + "/approve").header("Authorization", admin));
        error(post(path + "/settle").header("Authorization", operator), 40301);
        var paid = ok(post(path + "/settle").header("Authorization", finance)
                .content("{\"voucherNo\":\"PZ-MANUAL\"}"));
        assertThat(paid.get("voucherNo").asText()).isEqualTo("PZ-MANUAL");
        assertThat(ok(get(path)).at("/approvals/0/operator").asText()).isEqualTo("唐静（计划财务处）");
        assertThat(AuthContext.current()).isNull();
    }

    @Test
    void validatesRequiredFieldsAndActiveContract() throws Exception {
        error(post(PAYMENTS).content("{}"), 40001);
        error(submit(1, " ", "1", ""), 40001);
        error(submit(1, "zero", "0", ""), 40001);
        error(submit(1, "fractions", "0.001", ""), 40001);
        error(submit(3, "draft", "1", ""), 40904);
        error(submit(999999, "missing", "1", ""), 40401);
        error(get(PAYMENTS + "/999999"), 40401);
    }

    @Test
    void filtersAndPaginatesPaymentViews() throws Exception {
        long contract = activeContract();
        var first = ok(submit(contract, "page1", "1", "FILTER-1"));
        var last = ok(submit(contract, "page2", "2", "FILTER-2"));
        var page = ok(get(PAYMENTS).param("contractId", Long.toString(contract)).param("projectId", "2")
                .param("contractNo", first.get("contractNo").asText()).param("payStage", "PROGRESS")
                .param("status", "PENDING").param("applicant", "李").param("invoiceNo", "FILTER")
                .param("size", "1"));
        assertThat(page.get("total").asInt()).isEqualTo(2);
        assertThat(page.at("/rows/0/id")).isEqualTo(last.get("id"));
        assertThat(page.at("/rows/0/projectName").asText()).isNotBlank();
        assertThat(page.at("/rows/0/counterpartyName").asText()).isNotBlank();
        assertThat(ok(get(PAYMENTS).param("contractId", Long.toString(contract)).param("size", "1")
                .param("page", "2")).at("/rows/0/id")).isEqualTo(first.get("id"));
    }

    @Test
    void failedOutboxInsertRollsBackSettlementAndAllowsRetry() throws Exception {
        long contract = activeContract();
        var payment = ok(submit(contract, "rollback", "88.88", ""));
        String path = PAYMENTS + "/" + payment.get("id");
        ok(post(path + "/approve"));
        var before = projectPaid();
        // 在独立测试库里模拟最后一步发件箱写入失败，检验前面的账务操作是否一起回滚。
        jdbc.execute("ALTER TABLE outbox_event ADD CONSTRAINT test_no_pay CHECK (event_type <> 'PAYMENT_PAID'"
                + " OR aggregate_id <> '" + payment.get("id").asLong() + "')");
        try {
            error(post(path + "/settle"), 40902);
        } finally {
            jdbc.execute("ALTER TABLE outbox_event DROP CONSTRAINT test_no_pay");
        }
        balances(contract, "88.88", "0");
        assertThat(projectPaid()).isEqualByComparingTo(before);
        var detail = ok(get(path));
        assertThat(detail.at("/payment/status").asText()).isEqualTo("APPROVED");
        assertThat(detail.at("/payment/voucherNo").isNull()).isTrue();
        assertThat(detail.get("approvals").size()).isEqualTo(2);
        assertThat(ledgerTypes(payment.get("applyNo").asText())).containsExactly("PAY_FREEZE", "PAY_APPROVE");
        assertThat(events(payment)).containsExactly("PAYMENT_SUBMITTED", "PAYMENT_APPROVED");
        assertThat(concurrent(2, i -> post(path + "/settle"))).containsExactlyInAnyOrder(200, 40904);
        balances(contract, "0", "88.88");
        assertThat(projectPaid().subtract(before)).isEqualByComparingTo("88.88");
        reconcile();
    }

    @Test
    void twentyConcurrentRequestsFreezeExactlyEightAndReconcile() throws Exception {
        long contract = activeContract();
        var codes = concurrent(20, i -> submit(contract, "stress-" + i, "100000", ""));
        assertThat(codes).containsOnly(200, 40905);
        assertThat(codes.stream().filter(code -> code == 200)).hasSize(8);
        assertThat(codes.stream().filter(code -> code == 40905)).hasSize(12);
        balances(contract, "800000.00", "0");
        assertThat(jdbc.queryForObject("SELECT COUNT(DISTINCT apply_no) FROM payment_apply WHERE contract_id=?",
                Integer.class, contract)).isEqualTo(8);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(DISTINCT ledger_no) FROM fund_ledger WHERE contract_id=? AND biz_type='PAY_FREEZE'
                """, Integer.class, contract)).isEqualTo(8);
        reconcile();
        System.out.println("Concurrent payment codes: " + codes);
    }

    @Test
    void concurrentRetriesAndCrossContractInvoicesRemainUnique() throws Exception {
        long a = activeContract();
        long b = activeContract();
        assertThat(concurrent(6, i -> submit(a, "same-key", "1", "SAME"))).containsOnly(200);
        balances(a, "1", "0");
        var codes = concurrent(2, i -> submit(i == 0 ? a : b, "cross-" + i, "10", "CROSS"));
        assertThat(codes).containsExactlyInAnyOrder(200, 40901);
        assertThat(concurrent(10, i -> submit(i % 2 == 0 ? a : b, "parallel-" + i, "5", ""))).containsOnly(200);
        assertThat(jdbc.queryForObject("SELECT SUM(frozen_amount) FROM contract_info WHERE id IN (?,?)",
                BigDecimal.class, a, b)).isEqualByComparingTo("61");
        reconcile();
    }

    private List<Integer> concurrent(int count, IntFunction<MockHttpServletRequestBuilder> request) throws Exception {
        var start = new CyclicBarrier(count);
        var futures = new ArrayList<Future<Integer>>();
        try (var pool = Executors.newFixedThreadPool(count)) {
            for (int i = 0; i < count; i++) {
                var builder = request.apply(i).contentType(MediaType.APPLICATION_JSON);
                futures.add(pool.submit(() -> {
                    start.await(10, TimeUnit.SECONDS);
                    var result = mvc.perform(builder).andReturn().getResponse();
                    int code = json.readTree(result.getContentAsByteArray()).get("code").asInt();
                    assertThat(result.getStatus()).isEqualTo(code == 200 ? 200 : 409);
                    return code;
                }));
            }
            var codes = new ArrayList<Integer>();
            for (var future : futures) codes.add(future.get(30, TimeUnit.SECONDS));
            return codes;
        }
    }

    private long activeContract() throws Exception {
        var draft = ok(post(CONTRACTS).content("""
                {"projectId":2,"counterpartyId":3,"contractName":"付款测试合同",
                 "originalAmount":1000000,"maxPayRatio":80}
                """));
        long id = draft.get("id").asLong();
        ok(post(CONTRACTS + "/" + id + "/activate"));
        return id;
    }

    private MockHttpServletRequestBuilder submit(long contract, String key, String amount, String invoice) {
        return post(PAYMENTS).content("""
                {"contractId":%d,"idempotencyKey":"%s","payStage":"PROGRESS","applyAmount":%s,
                 "invoiceNo":"%s","applicant":"李工","remark":"本期进度款"}
                """.formatted(contract, key, amount, invoice));
    }

    private String login(String name, String role, String id) throws Exception {
        var user = ok(post(LOGIN).content("""
                {"username":"%s","password":"password123"}
                """.formatted(name)));
        String bearer = "Bearer " + user.get("token").asText();
        assertThat(user.get("role").asText()).isEqualTo(role);
        assertThat(user.get("userId").asText()).isEqualTo(id);
        assertThat(ok(get(ME).header("Authorization", bearer))).isEqualTo(user);
        return bearer;
    }

    private JsonNode ok(MockHttpServletRequestBuilder request) throws Exception {
        var result = mvc.perform(request.contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(200)).andReturn().getResponse();
        return json.readTree(result.getContentAsByteArray()).get("data");
    }

    private void error(MockHttpServletRequestBuilder request, int code) throws Exception {
        mvc.perform(request.contentType(MediaType.APPLICATION_JSON)).andExpect(status().is(code / 100))
                .andExpect(jsonPath("$.code").value(code)).andExpect(jsonPath("$.success").value(false));
    }

    private void balances(long contract, String frozen, String paid) {
        assertThat(jdbc.queryForObject("SELECT frozen_amount FROM contract_info WHERE id=?", BigDecimal.class, contract))
                .isEqualByComparingTo(frozen);
        assertThat(jdbc.queryForObject("SELECT paid_amount FROM contract_info WHERE id=?", BigDecimal.class, contract))
                .isEqualByComparingTo(paid);
    }

    private BigDecimal projectPaid() {
        return jdbc.queryForObject("SELECT paid_amount FROM project_info WHERE id=2", BigDecimal.class);
    }

    private List<String> ledgerTypes(String no) {
        return jdbc.queryForList("SELECT biz_type FROM fund_ledger WHERE biz_no=? ORDER BY id", String.class, no);
    }

    private List<String> events(JsonNode payment) {
        return jdbc.queryForList("""
                SELECT event_type FROM outbox_event WHERE aggregate_type='PAYMENT_APPLY' AND aggregate_id=?
                AND event_id LIKE 'evt-payment-%' AND status='NEW' AND next_retry_at IS NOT NULL ORDER BY id
                """, String.class, payment.get("id").asText());
    }

    private void reconcile() throws Exception {
        var report = ok(get("/api/v1/ledgers/reconcile"));
        assertThat(report.get("issues").toString()).isEqualTo("[]");
        assertThat(report.get("consistent").asBoolean()).isTrue();
    }
}
