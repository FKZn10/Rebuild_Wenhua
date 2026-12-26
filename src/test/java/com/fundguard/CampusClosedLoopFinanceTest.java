package com.fundguard;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fundguard.workflow.port.WorkflowEnginePort;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("local")
@Transactional
class CampusClosedLoopFinanceTest {
    private static final String PROJECTS = "/api/v1/projects";
    private static final String CONTRACTS = "/api/v1/contracts";
    private static final String CHANGES = "/api/v1/contract-changes";
    private static final String PAYMENTS = "/api/v1/payments";
    private static final String REPAIRS = "/api/v1/repairs";
    private static final String PROCUREMENTS = "/api/v1/procurements";
    private static final String SETTLEMENTS = "/api/v1/settlements";
    private static final String LEDGERS = "/api/v1/ledgers";

    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper json;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private ObjectProvider<WorkflowEnginePort> workflowPort;

    @Test
    void bug1BlocksContractSigningAndSupplementExceedingProjectBudget() throws Exception {
        long projectId = createProject("行政楼消防管网预算测试项目", "1000000.00");

        // 第一份合同 90 万签约生效成功。
        long c1 = createContract(projectId, 1L, "行政楼消防管网施工合同", "900000.00", "80");
        ok(post(CONTRACTS + "/" + c1 + "/activate"));
        assertThat(jdbc.queryForObject("SELECT contracted_amount FROM project_info WHERE id = ?",
                BigDecimal.class, projectId)).isEqualByComparingTo("900000.00");

        // 第二份合同 15 万尝试签约生效：90 万 + 15 万 > 100 万，拦截 40905。
        long c2 = createContract(projectId, 2L, "行政楼消防设备补充采购合同", "150000.00", "80");
        error(post(CONTRACTS + "/" + c2 + "/activate"), 409, 40905);
        assertThat(jdbc.queryForObject("SELECT status FROM contract_info WHERE id = ?",
                String.class, c2)).isEqualTo("DRAFT");
        assertThat(jdbc.queryForObject("SELECT contracted_amount FROM project_info WHERE id = ?",
                BigDecimal.class, projectId)).isEqualByComparingTo("900000.00");

        // 对合同 1 申请增补 15 万：审批入账时同样超 100 万项目总预算，拦截 40905。
        var change = ok(post(CHANGES).content("""
                {"contractId":%d,"changeType":"SUPPLEMENT","changeAmount":150000,"reason":"增补喷淋泵"}
                """.formatted(c1)));
        error(post(CHANGES + "/" + change.get("id") + "/approve"), 409, 40905);
        assertReconciled();
    }

    @Test
    void bug2BlocksDeductionBreachingMaxPayRatioCapAndRevalidatesBeforePay() throws Exception {
        long projectId = createProject("体育馆修缮核减红线测试", "2000000.00");
        long contractId = createContract(projectId, 1L, "体育馆屋面防水合同", "900000.00", "80");
        ok(post(CONTRACTS + "/" + contractId + "/activate"));

        // 已付 60 万 + 在途冻结 12 万 = 72 万（恰达 90 万 * 80% = 72 万上限）。
        var p1 = ok(submitPayment(contractId, "PROGRESS", "600000.00", "bug2-p1"));
        ok(post(PAYMENTS + "/" + p1.get("id") + "/approve"));
        ok(post(PAYMENTS + "/" + p1.get("id") + "/settle"));

        var p2 = ok(submitPayment(contractId, "PROGRESS", "120000.00", "bug2-p2"));
        assertThat(p2.get("status").asText()).isEqualTo("PENDING");

        // 核减 10 万后现价 80 万，80% 上限仅 64 万 < 72 万，必须在提交时即拦截 40905。
        error(post(CHANGES).content("""
                {"contractId":%d,"changeType":"DEDUCT","changeAmount":100000,"reason":"核减外墙面层"}
                """.formatted(contractId)), 409, 40905);

        // 验证财务出纳实付二次复核：审批通过 p2 后模拟异常压低比例，出款时仍被 40905 拦截。
        ok(post(PAYMENTS + "/" + p2.get("id") + "/approve"));
        jdbc.update("UPDATE contract_info SET max_pay_ratio = 70.00 WHERE id = ?", contractId);
        error(post(PAYMENTS + "/" + p2.get("id") + "/settle"), 409, 40905);
        jdbc.update("UPDATE contract_info SET max_pay_ratio = 80.00 WHERE id = ?", contractId);
        ok(post(PAYMENTS + "/" + p2.get("id") + "/settle"));
        assertReconciled();
    }

    @Test
    void bug3BlocksSettlementAndRetentionPaymentsBeforeSettlementApproval() throws Exception {
        long projectId = createProject("实验楼机电阶段控制测试", "1500000.00");
        long contractId = createContract(projectId, 1L, "实验楼机电安装合同", "800000.00", "80");
        ok(post(CONTRACTS + "/" + contractId + "/activate"));

        // 新合同直接申领质保金 -> 40904 拦截。
        error(submitPayment(contractId, "RETENTION", "20000.00", "bug3-ret-early"), 409, 40904);
        // 未完成结算审定直接申领结算款 -> 40904 拦截。
        error(submitPayment(contractId, "SETTLEMENT", "100000.00", "bug3-set-early"), 409, 40904);

        // 正常进度款申请可通过。
        var progress = ok(submitPayment(contractId, "PROGRESS", "100000.00", "bug3-prog-ok"));
        assertThat(progress.get("status").asText()).isEqualTo("PENDING");
        assertReconciled();
    }

    @Test
    void partialDeductionAssessReleasesDifferenceAndReconcilesZeroError() throws Exception {
        long projectId = createProject("博学楼二期投控核减测试", "2000000.00");
        long contractId = createContract(projectId, 1L, "博学楼走廊吊顶合同", "1000000.00", "85");
        ok(post(CONTRACTS + "/" + contractId + "/activate"));

        // 申请 12 万，冻结 12 万。
        var applied = ok(submitPayment(contractId, "PROGRESS", "120000.00", "assess-12w"));
        long payId = applied.get("id").asLong();
        String applyNo = applied.get("applyNo").asText();
        money(ok(get(CONTRACTS + "/" + contractId)).get("contract"), "frozenAmount", "120000.00");

        // 投控核定 10 万（核减 2 万）-> 立即释放 2 万冻结额并写 PAY_UNFREEZE 流水。
        var assessed = ok(post(PAYMENTS + "/" + payId + "/assess").content("""
                {"approvedAmount":100000.00,"deductReason":"核减超报吊顶面积 2 万元","operator":"陈默"}
                """));
        money(assessed, "applyAmount", "120000.00");
        money(assessed, "approvedAmount", "100000.00");
        money(assessed, "deductAmount", "20000.00");
        assertThat(assessed.get("deductReason").asText()).contains("核减超报吊顶面积");
        money(ok(get(CONTRACTS + "/" + contractId)).get("contract"), "frozenAmount", "100000.00");

        var unfreezeCount = jdbc.queryForObject("""
                SELECT COUNT(*) FROM fund_ledger
                WHERE biz_no = ? AND biz_type = 'PAY_UNFREEZE' AND delta_amount = 20000.00
                  AND remark LIKE '%投控核减释放差额%'
                """, Integer.class, applyNo);
        assertThat(unfreezeCount).isEqualTo(1);

        // 审批通过并实付 10 万 -> 冻结归零、实付 10 万，全库 0 误差对平。
        ok(post(PAYMENTS + "/" + payId + "/approve"));
        var settled = ok(post(PAYMENTS + "/" + payId + "/settle"));
        assertThat(settled.get("status").asText()).isEqualTo("PAID");
        var contractAfter = ok(get(CONTRACTS + "/" + contractId)).get("contract");
        money(contractAfter, "frozenAmount", "0.00");
        money(contractAfter, "paidAmount", "100000.00");
        money(contractAfter, "availableAmount", "900000.00");
        assertReconciled();
    }

    @Test
    void fullCampusClosedLoopFromRepairTriageToRetentionAndProjectBoard() throws Exception {
        // 1. 报修申报 -> 分流转正式立项（自动建项目并回填 linkedProjectId）。
        var repair = ok(post(REPAIRS).content("""
                {"title":"文华楼学术报告厅灯光音响及消防改造","buildingName":"文华楼","locationDetail":"二层学术报告厅",
                 "reporterDept":"教务处","reporterName":"刘老师","reporterPhone":"027-87592001",
                 "estimatedAmount":1000000.00,"description":"报告厅线路老化且消防喷淋需同步升级"}
                """));
        long repairId = repair.get("id").asLong();
        assertThat(repair.get("reportNo").asText()).startsWith("BX-");

        var triaged = ok(post(REPAIRS + "/" + repairId + "/triage").content("""
                {"routeType":"FORMAL_PROJECT","triageRemark":"核实需整体升级，转正式立项",
                 "projectName":"文华楼学术报告厅升级改造工程","budgetAmount":1000000.00,
                 "fundCode":"WH-JF-2026-99","fundName":"学术场所改善专项","fundSource":"FISCAL","managerName":"周明"}
                """));
        assertThat(triaged.get("routeType").asText()).isEqualTo("FORMAL_PROJECT");
        assertThat(triaged.get("status").asText()).isEqualTo("IN_PROGRESS");
        long projectId = triaged.get("linkedProjectId").asLong();
        assertThat(projectId).isPositive();

        // 2. 采购结果登记（超预算拦截 40905；预算内登记成功）。
        error(post(PROCUREMENTS).content("""
                {"projectId":%d,"title":"报告厅施工超预算采购","procMethod":"COMPETITIVE_NEGOTIATION",
                 "winnerCounterpartyId":1,"dealAmount":1050000.00,"dealDate":"2026-04-12"}
                """.formatted(projectId)), 409, 40905);

        var proc = ok(post(PROCUREMENTS).content("""
                {"projectId":%d,"title":"文华楼学术报告厅改造施工磋商","procMethod":"COMPETITIVE_NEGOTIATION",
                 "winnerCounterpartyId":1,"dealAmount":900000.00,"dealDate":"2026-04-12",
                 "docRef":"WH-CS-2026-099","remark":"竞争性磋商成交"}
                """.formatted(projectId)));
        long procId = proc.get("id").asLong();
        assertThat(proc.get("procNo").asText()).startsWith("CG-");

        // 3. 关联采购结果创建合同并生效（若流程引擎存在，也验证合同会签入口）。
        var draft = ok(post(CONTRACTS).content("""
                {"projectId":%d,"counterpartyId":1,"procurementId":%d,"needAuditPush":1,
                 "contractName":"文华楼学术报告厅升级施工合同","originalAmount":900000.00,"maxPayRatio":80}
                """.formatted(projectId, procId)));
        long contractId = draft.get("id").asLong();
        if (workflowPort.getIfAvailable() != null) {
            var signing = ok(post(CONTRACTS + "/" + contractId + "/start-sign").content("""
                    {"comment":"发起三方并行会签","ccRoles":["LEADER"]}
                    """));
            assertThat(signing.get("wfInstanceId").asLong()).isPositive();
        }
        ok(post(CONTRACTS + "/" + contractId + "/activate"));
        assertThat(jdbc.queryForObject("SELECT status FROM procurement_record WHERE id = ?",
                String.class, procId)).isEqualTo("CONTRACTED");

        // 4. 支付首期进度款 60 万。
        var prog = ok(submitPayment(contractId, "PROGRESS", "600000.00", "loop-prog-1"));
        ok(post(PAYMENTS + "/" + prog.get("id") + "/approve"));
        ok(post(PAYMENTS + "/" + prog.get("id") + "/settle"));

        // 5. 未通过竣工验收前发起结算送审 -> 40904 拦截。
        error(post(SETTLEMENTS).content("""
                {"contractId":%d,"submittedAmount":900000.00,"retentionRate":3.00,"startWorkflow":false}
                """.formatted(contractId)), 409, 40904);

        // 模拟一条已审批通过的入校与竣工验收单，验证结算准入及看板身份证脱敏。
        jdbc.update("""
                INSERT INTO site_entry_apply
                    (apply_no, project_id, contract_id, contractor_name, site_leader, leader_phone,
                     work_location, plan_period, work_summary, workers_json, status, applicant)
                VALUES
                    ('RX-2026-999', ?, ?, '武汉光谷建工集团有限公司', '刘建国', '13871001122',
                     '文华楼二层报告厅', '2026-04-15 至 2026-06-30', '报告厅改造施工入校',
                     '[{"name":"刘建国","gender":"男","idCard":"420111198505121234","trade":"项目经理","phone":"13871001122"}]',
                     'APPROVED', '林青')
                """, projectId, contractId);
        jdbc.update("""
                INSERT INTO completion_acceptance
                    (acceptance_no, project_id, contract_id, repair_id, acceptance_date,
                     scope_summary, conclusion, hazard_closed, status, applicant)
                VALUES
                    ('YS-2026-999', ?, ?, ?, ?, '报告厅灯光音响及消防联合验收合格', 'PASS', 1, 'APPROVED', '林青')
                """, projectId, contractId, repairId, LocalDate.of(2026, 7, 1));

        // 6. 发起工程结算送审 -> 推送审计写 Outbox -> 审定造价 88 万（质保金 3% = 26,400 元）。
        var settlement = ok(post(SETTLEMENTS).content("""
                {"contractId":%d,"submittedAmount":900000.00,"retentionRate":3.00,
                 "retentionDueDate":"2027-07-01","needAuditPush":1,"startWorkflow":false}
                """.formatted(contractId)));
        long settlementId = settlement.get("id").asLong();
        assertThat(settlement.get("settlementNo").asText()).startsWith("JS-");

        var pushed = ok(post(SETTLEMENTS + "/" + settlementId + "/push-audit").content("""
                {"auditFeedback":"审计复核工程量，建议审定 88 万元"}
                """));
        assertThat(pushed.get("auditPushStatus").asText()).isEqualTo("SENT");
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM outbox_event
                WHERE aggregate_type = 'PROJECT_SETTLEMENT' AND aggregate_id = ? AND event_type = 'AUDIT_PUSH'
                """, Integer.class, Long.toString(settlementId))).isEqualTo(1);

        var approvedSettlement = ok(post(SETTLEMENTS + "/" + settlementId + "/approve").content("""
                {"prelimAmount":885000.00,"approvedAmount":880000.00,"retentionRate":3.00,
                 "retentionDueDate":"2027-07-01","auditFeedback":"审定造价 88 万元，预留 3% 质保金"}
                """));
        assertThat(approvedSettlement.get("status").asText()).isEqualTo("APPROVED");
        money(approvedSettlement, "retentionAmount", "26400.00");
        money(approvedSettlement, "deductAmount", "20000.00");

        var contractAfterSettle = ok(get(CONTRACTS + "/" + contractId)).get("contract");
        money(contractAfterSettle, "settledAmount", "880000.00");
        money(contractAfterSettle, "retentionAmount", "26400.00");

        // 7. 结算尾款支付：可付上限 = 880,000 - 26,400 = 853,600，已付 600,000 -> 尾款最多 253,600。
        error(submitPayment(contractId, "SETTLEMENT", "253600.01", "loop-set-over"), 409, 40905);
        var setPay = ok(submitPayment(contractId, "SETTLEMENT", "253600.00", "loop-set-ok"));
        ok(post(PAYMENTS + "/" + setPay.get("id") + "/approve"));
        ok(post(PAYMENTS + "/" + setPay.get("id") + "/settle"));

        // 8. 质保金返还：可返还 26,400 元；多申请 0.01 被拦；全额返还后再申请被拦 40904。
        error(submitPayment(contractId, "RETENTION", "26400.01", "loop-ret-over"), 409, 40905);
        var retPay = ok(submitPayment(contractId, "RETENTION", "26400.00", "loop-ret-ok"));
        ok(post(PAYMENTS + "/" + retPay.get("id") + "/approve"));
        ok(post(PAYMENTS + "/" + retPay.get("id") + "/settle"));
        error(submitPayment(contractId, "RETENTION", "0.01", "loop-ret-again"), 409, 40904);

        // 9. 报修销项。
        var closedRepair = ok(post(REPAIRS + "/" + repairId + "/close"));
        assertThat(closedRepair.get("status").asText()).isEqualTo("CLOSED");

        // 10. 经费台账、下钻与项目看板聚合校验。
        var ledgerRows = ok(get(PROJECTS + "/budget-ledger").param("keyword", "WH-JF-2026-99"));
        assertThat(ledgerRows.size()).isEqualTo(1);
        money(ledgerRows.get(0), "budgetAmount", "1000000.00");
        money(ledgerRows.get(0), "contractedAmount", "900000.00");
        money(ledgerRows.get(0), "paidAmount", "880000.00");
        money(ledgerRows.get(0), "appliedAmount", "880000.00");
        money(ledgerRows.get(0), "remainingBudget", "100000.00");

        var details = ok(get(PROJECTS + "/" + projectId + "/budget-details"));
        assertThat(details.get("contracts").size()).isEqualTo(1);
        assertThat(details.get("payments").size()).isEqualTo(3);

        var board = ok(get(PROJECTS + "/" + projectId + "/board"));
        assertThat(board.at("/project/id").asLong()).isEqualTo(projectId);
        assertThat(board.get("repairs").size()).isEqualTo(1);
        assertThat(board.get("procurements").size()).isEqualTo(1);
        assertThat(board.get("counterparties").size()).isEqualTo(1);
        assertThat(board.get("contracts").size()).isEqualTo(1);
        assertThat(board.get("payments").size()).isEqualTo(3);
        assertThat(board.get("siteEntries").size()).isEqualTo(1);
        assertThat(board.at("/siteEntries/0/workers/0/idCard").asText()).isEqualTo("420111********1234");
        assertThat(board.get("acceptances").size()).isEqualTo(1);
        assertThat(board.get("settlements").size()).isEqualTo(1);

        // 全库 0 误差对账！
        assertReconciled();
    }

    private long createProject(String name, String budget) throws Exception {
        var created = ok(post(PROJECTS).content("""
                {"projectName":"%s","budgetAmount":%s,"managerName":"周明","fundSource":"FISCAL"}
                """.formatted(name, budget)));
        return created.get("id").asLong();
    }

    private long createContract(long projectId, long partyId, String name, String amount, String ratio) throws Exception {
        var draft = ok(post(CONTRACTS).content("""
                {"projectId":%d,"counterpartyId":%d,"contractName":"%s","originalAmount":%s,"maxPayRatio":%s}
                """.formatted(projectId, partyId, name, amount, ratio)));
        return draft.get("id").asLong();
    }

    private MockHttpServletRequestBuilder submitPayment(long contractId, String stage, String amount, String key) {
        return post(PAYMENTS).content("""
                {"contractId":%d,"payStage":"%s","applyAmount":%s,"idempotencyKey":"%s","applicant":"林青"}
                """.formatted(contractId, stage, amount, key));
    }

    private JsonNode ok(MockHttpServletRequestBuilder request) throws Exception {
        var response = mvc.perform(request.contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andReturn().getResponse();
        return json.readTree(response.getContentAsByteArray()).get("data");
    }

    private void error(MockHttpServletRequestBuilder request, int statusCode, int code) throws Exception {
        mvc.perform(request.contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().is(statusCode))
                .andExpect(jsonPath("$.code").value(code))
                .andExpect(jsonPath("$.success").value(false));
    }

    private void money(JsonNode node, String field, String expected) {
        assertThat(new BigDecimal(node.get(field).asText())).as(field).isEqualByComparingTo(expected);
    }

    private void assertReconciled() throws Exception {
        var report = ok(get(LEDGERS + "/reconcile"));
        assertThat(report.get("issues").toString()).isEqualTo("[]");
        assertThat(report.get("consistent").asBoolean()).isTrue();
    }
}
