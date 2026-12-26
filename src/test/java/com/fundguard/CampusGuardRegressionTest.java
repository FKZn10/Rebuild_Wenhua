package com.fundguard;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fundguard.common.auth.JwtTokenService;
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
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

@SpringBootTest(properties = {
        "fundguard.auth.enforce=true",
        "fundguard.workflow.enforce=true",
        "spring.datasource.url=jdbc:h2:mem:guard_regression;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1"
})
@ActiveProfiles("local")
@AutoConfigureMockMvc
class CampusGuardRegressionTest {
    private static final String API = "/api/v1/";
    private static final String WF = API + "workflows/";
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate db;
    @Autowired JwtTokenService tokens;

    private JsonNode call(String user, MockHttpServletRequestBuilder request, Object body) throws Exception {
        if (body != null) request.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsBytes(body));
        var response = mvc.perform(request.header("Authorization", "Bearer " + tokens.login(user, "password123").token()))
                .andReturn().getResponse();
        var result = json.readTree(response.getContentAsByteArray());
        assertThat(response.getStatus()).as(result.toString()).isEqualTo(
                result.path("success").asBoolean() ? 200 : result.get("code").asInt() / 100);
        return result;
    }

    private JsonNode ok(String user, String path, Object body) throws Exception {
        var result = call(user, post(API + path), body);
        assertThat(result.get("code").asInt()).as(result.toString()).isEqualTo(200);
        return result.get("data");
    }

    private void blocked(String user, String path, Object body, int code) throws Exception {
        assertThat(call(user, post(API + path), body).get("code").asInt()).as(path).isEqualTo(code);
    }

    private long project(int budget) throws Exception {
        return ok("operator", "projects", Map.of("budgetAmount", budget, "projectName", "审核项目",
                "managerName", "张工")).get("id").asLong();
    }

    private long draft(long project, int amount) throws Exception {
        return ok("operator", "contracts", Map.of("contractName", "审核合同", "projectId", project,
                "counterpartyId", 1, "originalAmount", amount, "maxPayRatio", 100)).get("id").asLong();
    }

    private long signed() throws Exception {
        long id = draft(project(2000000), 1000000);
        return signContract(id, 1000000);
    }

    private long signContract(long contractId, int amount) throws Exception {
        long wf = ok("operator", "contracts/" + contractId + "/start-sign", null).get("wfInstanceId").asLong();
        sign(wf, "admin", Map.of());
        sign(wf, "audit", Map.of());
        sign(wf, "finance", Map.of());
        if (amount >= 500000) {
            sign(wf, "leader", Map.of());
        }
        return contractId;
    }

    private void approvePaymentWorkflow(long wf, int amount) throws Exception {
        sign(wf, "audit", Map.of());
        sign(wf, "admin", Map.of());
        sign(wf, "finance", Map.of());
        if (amount >= 500000) {
            sign(wf, "leader", Map.of());
        }
    }

    private void approveSettlementWorkflow(long wf, int approvedAmount, int retentionRate, LocalDate dueDate) throws Exception {
        sign(wf, "audit", Map.of("prelimAmount", approvedAmount));
        sign(wf, "admin", Map.of("approvedAmount", approvedAmount, "retentionRate", retentionRate,
                "retentionDueDate", dueDate.toString()));
        sign(wf, "finance", Map.of());
        if (approvedAmount >= 500000) {
            sign(wf, "leader", Map.of());
        }
    }

    private Map<String, Object> payment(long contract, String stage, int amount, boolean workflow) {
        return Map.of("contractId", contract, "payStage", stage, "applyAmount", amount,
                "startWorkflow", workflow, "idempotencyKey", UUID.randomUUID().toString());
    }

    private String task(long wf, String user) {
        return "workflows/tasks/" + db.queryForObject("""
                SELECT id FROM wf_task WHERE instance_id = ? AND status = 'PENDING' AND assignee_role = ?
                """, Long.class, wf, user.toUpperCase(java.util.Locale.ROOT)) + "/";
    }

    private JsonNode sign(long wf, String user, Map<String, ?> fields) throws Exception {
        return ok(user, task(wf, user) + "approve", Map.of("fieldValues", fields));
    }

    private List<Integer> race(Callable<JsonNode> one, Callable<JsonNode> two) throws Exception {
        var gate = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var a = pool.submit(() -> { gate.await(); return one.call().get("code").asInt(); });
            var b = pool.submit(() -> { gate.await(); return two.call().get("code").asInt(); });
            return List.of(a.get(10, TimeUnit.SECONDS), b.get(10, TimeUnit.SECONDS));
        }
    }

    private void accepted(long contract) {
        db.update("""
                INSERT INTO completion_acceptance (acceptance_no, project_id, contract_id, acceptance_date,
                    scope_summary, conclusion, hazard_closed, status, applicant)
                SELECT ?, project_id, id, CURRENT_DATE, '验收合格', 'PASS', 1, 'APPROVED', '经办人'
                FROM contract_info WHERE id = ?
                """, "YS-T-" + contract, contract);
    }

    private void reconciled() throws Exception {
        var result = call("finance", get(API + "ledgers/reconcile"), null).get("data");
        assertThat(result.get("consistent").asBoolean()).as(result.toString()).isTrue();
    }

    @Test
    void preventsRoleAndInstanceEnumerationAndUnauthorizedWrites() throws Exception {
        for (String path : List.of("tasks/todo", "tasks/done", "tasks/sent", "coordinations/pending",
                "coordinations/done", "cc")) {
            assertThat(call("operator", get(WF + path).param("role", "ADMIN"), null).get("code").asInt())
                    .as(path).isEqualTo(40301);
        }
        assertThat(call("audit", get(WF + "tasks/sent").param("initiatorId", "1002"), null)
                .get("code").asInt()).isEqualTo(40301);
        blocked("finance", "projects", Map.of(), 40301);
        blocked("leader", "counterparties", Map.of(), 40301);
        long id = draft(project(500), 500);
        long wf = ok("operator", "contracts/" + id + "/start-sign", null).get("wfInstanceId").asLong();
        assertThat(call("leader", get(WF + "instances/" + wf), null).get("code").asInt()).isEqualTo(40301);
        assertThat(call("leader", get(WF + "instances/by-biz").param("bizType", "CONTRACT_SIGN")
                .param("bizId", "" + id), null).get("code").asInt()).isEqualTo(40301);
        assertThat(call("leader", get(WF + "instances").param("projectId",
                db.queryForObject("SELECT project_id FROM contract_info WHERE id=?", String.class, id)), null)
                .at("/data/total").asInt(-1)).isZero();
        blocked("operator", "workflows/instances/" + wf + "/push-audit", null, 40904);
        assertThat(call("operator", get(API + "site/entries").param("unmask", "true"), null).toString())
                .doesNotContain("420111198505121234").contains("420111********1234");
    }

    @Test
    void concurrentStartsCannotDuplicateOrBypassSignatures() throws Exception {
        long id = draft(project(100), 100);
        String path = "contracts/" + id;
        Callable<JsonNode> start = () -> call("operator", post(API + path + "/start-sign"), null);
        assertThat(race(start, start)).containsExactlyInAnyOrder(200, 40904);
        blocked("admin", path + "/activate", null, 40904);
        assertThat(call("operator", put(API + path), Map.of("originalAmount", 1)).get("code").asInt()).isEqualTo(40904);
        long wf = db.queryForObject("SELECT wf_instance_id FROM contract_info WHERE id=?", Long.class, id);
        sign(wf, "admin", Map.of());
        sign(wf, "finance", Map.of());
        assertThat(sign(wf, "audit", Map.of()).at("/instance/status").asText()).isEqualTo("APPROVED");
        assertThat(db.queryForObject("SELECT COUNT(*) FROM fund_ledger WHERE contract_id=?", Integer.class, id)).isOne();
        reconciled();
    }

    @Test
    void procurementAndUnrelatedSigningCompeteForSameBudget() throws Exception {
        long project = project(100);
        long id = draft(project, 60);
        long wf = ok("operator", "contracts/" + id + "/start-sign", null).get("wfInstanceId").asLong();
        sign(wf, "admin", Map.of());
        sign(wf, "audit", Map.of());
        var procurement = Map.of("projectId", project, "title", "成交登记", "winnerCounterpartyId", 1,
                "dealAmount", 60, "procMethod", "DIRECT", "dealDate", LocalDate.now());
        String lastSign = task(wf, "finance") + "approve";
        assertThat(race(() -> call("operator", post(API + "procurements"), procurement),
                () -> call("finance", post(API + lastSign), Map.of())))
                .containsExactlyInAnyOrder(200, 40905);
        blocked("operator", "procurements", procurement, 40905);
        reconciled();
    }

    @Test
    void procurementCannotBeReusedOrMovedBetweenProjects() throws Exception {
        long project = project(200);
        long procurement = ok("operator", "procurements", Map.of("projectId", project, "title", "采购",
                "winnerCounterpartyId", 1, "dealAmount", 100, "procMethod", "DIRECT",
                "dealDate", LocalDate.now())).get("id").asLong();
        blocked("operator", "contracts", Map.of("projectId", project(200), "contractName", "跨项目",
                "counterpartyId", 1, "originalAmount", 100, "maxPayRatio", 90, "procurementId", procurement), 40001);
        var draft = Map.of("projectId", project, "contractName", "转签", "counterpartyId", 1,
                "originalAmount", 100, "maxPayRatio", 90, "procurementId", procurement);
        long first = ok("operator", "contracts", draft).get("id").asLong();
        long second = ok("operator", "contracts", draft).get("id").asLong();
        signContract(first, 100);
        blocked("operator", "contracts/" + second + "/start-sign", null, 40904);
        reconciled();
    }

    @Test
    void paymentUsesEffectiveAmountAndRejectsDirectAndConflictingDecisions() throws Exception {
        long contract = signed();
        var payment = ok("operator", "payments", payment(contract, "PROGRESS", 600000, true));
        String path = "payments/" + payment.get("id");
        long wf = payment.get("wfInstanceId").asLong();
        blocked("admin", path + "/approve", null, 40904);
        blocked("admin", path + "/reject", null, 40904);
        blocked("audit", path + "/assess", Map.of("approvedAmount", 1), 40904);
        blocked("audit", task(wf, "audit") + "approve", Map.of("fieldValues", Map.of("approvedAmount", "0.001")), 40001);
        sign(wf, "audit", Map.of("approvedAmount", 400000));
        sign(wf, "finance", Map.of("fundSource", "SELF_FUNDED"));
        blocked("admin", task(wf, "admin") + "approve",
                Map.of("fieldValues", Map.of("fundSource", "FISCAL")), 40904);
        var done = sign(wf, "admin", Map.of());
        assertThat(done.at("/instance/status").asText()).isEqualTo("APPROVED");
        assertThat(done.at("/instance/amount").asInt()).isEqualTo(400000);
        assertThat(ok("finance", path + "/settle", null).get("fundSource").asText()).isEqualTo("SELF_FUNDED");
        assertThat(db.queryForObject("SELECT paid_amount FROM contract_info WHERE id=?", BigDecimal.class, contract))
                .isEqualByComparingTo("400000");
        reconciled();
    }

    @Test
    void withdrawalAndFinalSignatureCannotBothCommit() throws Exception {
        long contract = signed();
        var payment = ok("operator", "payments", payment(contract, "PROGRESS", 100, true));
        long wf = payment.get("wfInstanceId").asLong();
        sign(wf, "audit", Map.of("approvedAmount", 80));
        sign(wf, "admin", Map.of());
        String last = task(wf, "finance") + "approve";
        assertThat(race(() -> call("finance", post(API + last), null),
                () -> call("operator", post(API + "payments/" + payment.get("id") + "/withdraw"), null)))
                .containsExactlyInAnyOrder(200, 40904);
        var status = db.queryForObject("SELECT status FROM wf_instance WHERE id=?", String.class, wf);
        assertThat(status).isIn("APPROVED", "WITHDRAWN");
        assertThat(db.queryForObject("SELECT status FROM payment_apply WHERE wf_instance_id=?", String.class, wf))
                .isEqualTo(status);
        assertThat(db.queryForObject("SELECT frozen_amount FROM contract_info WHERE id=?", BigDecimal.class, contract))
                .isEqualByComparingTo("APPROVED".equals(status) ? "80" : "0");
        reconciled();
    }

    @Test
    void changeRoutesAndPostsTheSameSignedAssessment() throws Exception {
        long contract = signed();
        var change = ok("operator", "contract-changes", Map.of("contractId", contract, "changeType", "DEDUCT",
                "changeAmount", 50000, "reason", "核减工程量", "startWorkflow", true));
        long wf = change.get("wfInstanceId").asLong();
        blocked("admin", "contract-changes/" + change.get("id") + "/approve", null, 40904);
        blocked("admin", "contract-changes/" + change.get("id") + "/reject", null, 40904);
        sign(wf, "audit", Map.of("assessedAmount", 500000));
        sign(wf, "admin", Map.of());
        sign(wf, "finance", Map.of());
        sign(wf, "leader", Map.of());
        assertThat(db.queryForObject("SELECT current_amount FROM contract_info WHERE id=?", BigDecimal.class, contract))
                .isEqualByComparingTo("500000");
        reconciled();
    }

    @Test
    void settlementIsUniqueAndCannotOverstateOrConsumeRetention() throws Exception {
        long contract = signed();
        accepted(contract);
        var body = Map.of("contractId", contract, "submittedAmount", 1100000, "startWorkflow", false);
        Callable<JsonNode> create = () -> call("operator", post(API + "settlements"), body);
        assertThat(race(create, create)).containsExactlyInAnyOrder(200, 40904);
        long id = db.queryForObject("SELECT id FROM project_settlement WHERE contract_id=?", Long.class, contract);
        long wf = db.queryForObject("SELECT wf_instance_id FROM project_settlement WHERE id=?", Long.class, id);
        blocked("audit", "settlements/" + id + "/approve", Map.of("approvedAmount", 600000), 40904);
        ok("operator", "payments", payment(contract, "PROGRESS", 490000, false));
        sign(wf, "audit", Map.of("prelimAmount", 600000));
        sign(wf, "admin", Map.of("approvedAmount", 500000, "retentionRate", 3,
                "retentionDueDate", LocalDate.now().plusDays(1).toString()));
        sign(wf, "finance", Map.of());
        // 终审时扣留质保金后不足以覆盖已冻结 490000 -> 40905 拦截
        blocked("leader", task(wf, "leader") + "approve", Map.of(), 40905);
        // 退回上一节点并改审定 600000 -> 正常通过
        ok("leader", task(wf, "leader") + "return", Map.of("returnTarget", "PREVIOUS"));
        sign(wf, "admin", Map.of("approvedAmount", 600000, "retentionRate", 3,
                "retentionDueDate", LocalDate.now().plusDays(1).toString()));
        sign(wf, "finance", Map.of());
        sign(wf, "leader", Map.of());
        blocked("operator", "settlements", body, 40904);
        blocked("operator", "payments", payment(contract, "RETENTION", 1, false), 40904);
        blocked("operator", "payments", payment(contract, "PROGRESS", 1, false), 40904);
        blocked("operator", "contract-changes", Map.of("contractId", contract,
                "changeType", "DEDUCT", "changeAmount", 1, "reason", "审定后核减"), 40904);
        reconciled();
    }

    @Test
    void returnedSettlementDoesNotReusePriorParallelFields() throws Exception {
        long contract = signed();
        accepted(contract);
        var settlement = ok("operator", "settlements", Map.of("contractId", contract,
                "submittedAmount", 800000, "retentionRate", 3));
        long wf = settlement.get("wfInstanceId").asLong();
        blocked("audit", "settlements/" + settlement.get("id") + "/approve", Map.of("approvedAmount", 10), 40904);
        sign(wf, "audit", Map.of("prelimAmount", 790000));
        assertThat(db.queryForObject("SELECT status FROM project_settlement WHERE wf_instance_id=?", String.class, wf))
                .isEqualTo("PRELIM_DONE");
        sign(wf, "finance", Map.of("approvedAmount", 650000, "retentionRate", 8));
        ok("admin", task(wf, "admin") + "return", Map.of("returnTarget", "PREVIOUS"));
        assertThat(db.queryForObject("SELECT prelim_amount FROM project_settlement WHERE wf_instance_id=?", BigDecimal.class, wf))
                .isNull();
        sign(wf, "audit", Map.of("prelimAmount", 780000));
        sign(wf, "admin", Map.of());
        sign(wf, "finance", Map.of());
        sign(wf, "leader", Map.of());
        assertThat(db.queryForObject("SELECT settled_amount FROM contract_info WHERE id=?", BigDecimal.class, contract))
                .isEqualByComparingTo("780000");
        assertThat(db.queryForObject("SELECT retention_amount FROM contract_info WHERE id=?", BigDecimal.class, contract))
                .isEqualByComparingTo("23400");
    }

    @Test
    void auditEventsAreSimulatedOnceForWorkflowAndSettlementWithoutPaymentFields() throws Exception {
        long contract = draft(project(1000), 1000);
        long wf = ok("operator", "contracts/" + contract + "/start-sign", null).get("wfInstanceId").asLong();
        sign(wf, "audit", Map.of());
        sign(wf, "admin", Map.of());
        sign(wf, "finance", Map.of());
        ok("admin", "workflows/instances/" + wf + "/push-audit", null);
        accepted(contract);
        long settlement = ok("operator", "settlements", Map.of("contractId", contract,
                "submittedAmount", 950, "startWorkflow", false)).get("id").asLong();
        ok("operator", "settlements/" + settlement + "/push-audit", null);
        var auditEvents = call("finance", get(API + "outbox").param("eventType", "AUDIT_PUSH"), null).at("/data/rows");
        assertThat(auditEvents.size()).isGreaterThanOrEqualTo(2);
        for (var event : auditEvents) {
            assertThat(event.get("eventType").asText()).isEqualTo("AUDIT_PUSH");
            assertThat(event.get("payload").isNull()).isTrue();
        }
        for (int i = 0; i < 3; i++) ok("admin", "outbox/dispatch", null);
        assertThat(db.queryForObject("SELECT audit_push_status FROM wf_instance WHERE id=?", String.class, wf))
                .isEqualTo("SENT");
        assertThat(db.queryForObject("SELECT audit_push_status FROM project_settlement WHERE id=?",
                String.class, settlement)).isEqualTo("SENT");
        String event = db.queryForObject("""
                SELECT event_id FROM outbox_event WHERE aggregate_id=? AND aggregate_type='CONTRACT_SIGN'
                AND event_type='AUDIT_PUSH' AND status='SENT'
                """, String.class, "" + contract);
        db.update("UPDATE outbox_event SET status='NEW' WHERE event_id=?", event);
        ok("admin", "outbox/dispatch", null);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM processed_event WHERE event_id=?",
                Integer.class, event)).isOne();
        reconciled();
    }

    @Test
    void inFlightDefinitionSnapshotSurvivesTemplateEdits() throws Exception {
        long id = draft(project(600000), 600000);
        long wf = ok("operator", "contracts/" + id + "/start-sign", null).get("wfInstanceId").asLong();
        long node = db.queryForObject("SELECT id FROM wf_node WHERE definition_id=1 AND step_order=2", Long.class);
        try {
            assertThat(call("admin", put(WF + "nodes/" + node), Map.of("minAmount", 900000))
                    .get("code").asInt()).isEqualTo(200);
            sign(wf, "admin", Map.of());
            sign(wf, "audit", Map.of());
            assertThat(sign(wf, "finance", Map.of()).at("/instance/status").asText()).isEqualTo("RUNNING");
            sign(wf, "leader", Map.of());
        } finally {
            db.update("UPDATE wf_node SET min_amount=500000 WHERE id=?", node);
        }
    }

    @Test
    void retentionDueDateIsRecheckedAndPaidRetentionIsNotDeductedTwice() throws Exception {
        long contract = signed();
        accepted(contract);
        var st = ok("operator", "settlements", Map.of("contractId", contract,
                "submittedAmount", 1000, "startWorkflow", false));
        approveSettlementWorkflow(st.get("wfInstanceId").asLong(), 1000, 3, LocalDate.now());
        var retPay = ok("operator", "payments", payment(contract, "RETENTION", 30, false));
        approvePaymentWorkflow(retPay.get("wfInstanceId").asLong(), 30);
        String pay = "payments/" + retPay.get("id");
        db.update("UPDATE contract_info SET retention_due_date=? WHERE id=?", LocalDate.now().plusDays(1), contract);
        blocked("finance", pay + "/settle", null, 40904);
        db.update("UPDATE contract_info SET retention_due_date=? WHERE id=?", LocalDate.now(), contract);
        ok("finance", pay + "/settle", null);
        blocked("operator", "payments", payment(contract, "RETENTION", 1, false), 40904);
        var setPay = ok("operator", "payments", payment(contract, "SETTLEMENT", 970, false));
        approvePaymentWorkflow(setPay.get("wfInstanceId").asLong(), 970);
        ok("finance", "payments/" + setPay.get("id") + "/settle", null);
        reconciled();
    }

    @Test
    void rectificationDoesNotUnlockSettlementOrClosure() throws Exception {
        long contract = signed();
        long project = db.queryForObject("SELECT project_id FROM contract_info WHERE id=?", Long.class, contract);
        var acceptance = ok("operator", "site/acceptances", Map.of("projectId", project, "contractId", contract,
                "acceptanceDate", LocalDate.now(), "scopeSummary", "需整改"));
        long wf = acceptance.get("wfInstanceId").asLong();
        sign(wf, "admin", Map.of("conclusion", "RECTIFY"));
        sign(wf, "audit", Map.of());
        sign(wf, "finance", Map.of());
        blocked("operator", "settlements", Map.of("contractId", contract, "submittedAmount", 100), 40904);
        blocked("operator", "site/acceptances/" + acceptance.get("id") + "/close-hazard", null, 40904);
    }

    @Test
    void enforcesWorkflowEvenWhenClientPassesStartWorkflowFalse() throws Exception {
        long p = project(1000000);
        long c = draft(p, 900000);
        // 正式环境未会签的合同禁止直接生效
        blocked("admin", "contracts/" + c + "/activate", null, 40904);
        blocked("operator", "contracts/" + c + "/activate", null, 40904);
        signContract(c, 900000);

        // 客户端传 startWorkflow=false 提交 60 万付款仍强制自动起会签，且禁止管理员单批
        var pay = ok("operator", "payments", payment(c, "PROGRESS", 600000, false));
        assertThat(pay.get("wfInstanceId").asLong()).isPositive();
        blocked("admin", "payments/" + pay.get("id") + "/approve", null, 40904);
        blocked("audit", "payments/" + pay.get("id") + "/assess", Map.of("approvedAmount", 500000), 40904);

        // 客户端传 startWorkflow=false 提交变更仍强制起会签，且禁止直批
        var change = ok("operator", "contract-changes", Map.of("contractId", c, "changeType", "VISA",
                "changeAmount", 50000, "reason", "增设线槽", "startWorkflow", false));
        assertThat(change.get("wfInstanceId").asLong()).isPositive();
        blocked("admin", "contract-changes/" + change.get("id") + "/approve", null, 40904);
        reconciled();
    }

    @Test
    void repairClosureValidatesRouteTypeAcceptanceAndCompletionRemark() throws Exception {
        // 1. 待分流报修单禁止直接销项
        long pendingId = ok("operator", "repairs", Map.of(
                "title", "笃志楼201门锁松动", "buildingName", "笃志楼", "reporterDept", "经济管理学部",
                "reporterName", "陈老师", "estimatedAmount", 1200, "description", "门锁损坏")).get("id").asLong();
        blocked("admin", "repairs/" + pendingId + "/close", Map.of("closeRemark", "直接关"), 40904);

        // 2. 零星维修不填完工确认说明被 40001 拦截，填写后正常销项
        ok("admin", "repairs/" + pendingId + "/triage", Map.of("routeType", "MINOR_REPAIR", "triageRemark", "派后勤班组处理"));
        blocked("admin", "repairs/" + pendingId + "/close", Map.of(), 40001);
        var minorClosed = ok("admin", "repairs/" + pendingId + "/close", Map.of("closeRemark", "已更换门锁并经经管学部签字确认"));
        assertThat(minorClosed.get("status").asText()).isEqualTo("CLOSED");
        assertThat(minorClosed.get("closeRemark").asText()).contains("已更换门锁");

        // 3. 正式立项在无合同/无竣工验收合格前禁止销项，验收 PASS 后允许销项并回写 hazard_closed=1
        long formalId = ok("operator", "repairs", Map.of(
                "title", "文博楼东侧屋面防渗改造", "buildingName", "文博楼（图书馆）", "reporterDept", "图书馆",
                "reporterName", "李老师", "estimatedAmount", 300000, "description", "顶层漏水")).get("id").asLong();
        var triaged = ok("admin", "repairs/" + formalId + "/triage", Map.of(
                "routeType", "FORMAL_PROJECT", "projectName", "文博楼屋面防渗工程", "budgetAmount", 300000));
        long projId = triaged.get("linkedProjectId").asLong();
        blocked("admin", "repairs/" + formalId + "/close", Map.of("closeRemark", "提前关单"), 40904);

        long c = draft(projId, 260000);
        signContract(c, 260000);
        db.update("""
                INSERT INTO completion_acceptance (acceptance_no, project_id, contract_id, repair_id, acceptance_date,
                    scope_summary, conclusion, hazard_closed, status, applicant)
                VALUES (?, ?, ?, ?, CURRENT_DATE, '屋面防渗竣工验收合格', 'PASS', 0, 'APPROVED', '林青')
                """, "YS-CLOSE-" + formalId, projId, c, formalId);
        var formalClosed = ok("admin", "repairs/" + formalId + "/close", Map.of());
        assertThat(formalClosed.get("status").asText()).isEqualTo("CLOSED");
        assertThat(db.queryForObject("SELECT hazard_closed FROM completion_acceptance WHERE repair_id = ?",
                Integer.class, formalId)).isOne();
    }

    @Test
    void cancelApprovedPaymentUnfreezesFundsAndReleasesInvoice() throws Exception {
        long c = signed();
        var pay = ok("operator", "payments", Map.of("contractId", c, "payStage", "PROGRESS",
                "applyAmount", 120000, "invoiceNo", "FP-CANCEL-01", "idempotencyKey", "cancel-ap-01"));
        approvePaymentWorkflow(pay.get("wfInstanceId").asLong(), 120000);
        assertThat(db.queryForObject("SELECT frozen_amount FROM contract_info WHERE id=?", BigDecimal.class, c))
                .isEqualByComparingTo("120000");

        // 财务打款前取消待付 -> 状态变为 REJECTED，冻结清零，发票释放可重用，全库 0 误差对账
        blocked("operator", "payments/" + pay.get("id") + "/cancel-approved", Map.of("comment", "越权取消"), 40301);
        var cancelled = ok("finance", "payments/" + pay.get("id") + "/cancel-approved",
                Map.of("comment", "收款方开户行变更，取消待付重新申报"));
        assertThat(cancelled.get("status").asText()).isEqualTo("REJECTED");
        assertThat(db.queryForObject("SELECT frozen_amount FROM contract_info WHERE id=?", BigDecimal.class, c))
                .isEqualByComparingTo("0");

        var reSubmitted = ok("operator", "payments", Map.of("contractId", c, "payStage", "PROGRESS",
                "applyAmount", 120000, "invoiceNo", "FP-CANCEL-01", "idempotencyKey", "cancel-ap-02"));
        assertThat(reSubmitted.get("status").asText()).isEqualTo("PENDING");
        reconciled();
    }
}
