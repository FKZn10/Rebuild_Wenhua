package com.fundguard;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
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
import java.time.Year;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("local")
@Transactional
class ContractAndChangeFlowTest {
    private static final String PROJECTS = "/api/v1/projects";
    private static final String PARTIES = "/api/v1/counterparties";
    private static final String CONTRACTS = "/api/v1/contracts";
    private static final String CHANGES = "/api/v1/contract-changes";
    private static final String LEDGERS = "/api/v1/ledgers";

    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper json;
    @Autowired private JdbcTemplate jdbc;

    @Test
    void projectBalancesAndRegistryFilters() throws Exception {
        var page = ok(get(PROJECTS).param("projectCode", "XM-2026").param("managerName", "周")
                .param("projectName", "博学楼"));
        assertThat(page.get("total").asLong()).isEqualTo(1);
        var road = page.get("rows").get(0);
        money(road, "frozenAmount", "2000000");
        money(road, "availableAmount", "9500000");
        money(project("XM-2026-002"), "availableAmount", "0");

        var added = ok(post(PROJECTS).content("""
                {"projectName":"测试桥梁","managerName":"陈工","budgetAmount":0,"projectCode":" "}
                """));
        assertThat(added.get("projectCode").asText()).matches("XM-" + Year.now() + "-[0-9]{3}");
        money(added, "contractedAmount", "0");
        money(added, "frozenAmount", "0");
        var party = ok(post(PARTIES).content("""
                {"companyName":"桥梁设计院","creditCode":"91421200MA00000009","partyType":"DESIGN",
                 "bankAccount":"00017","contactName":"小李"}
                """));
        var found = ok(get(PARTIES).param("keyword", "桥梁").param("partyType", "DESIGN"));
        assertThat(found.get("total").asInt()).isOne();
        assertThat(found.at("/rows/0/id")).isEqualTo(party.get("id"));
        assertThat(found.at("/rows/0/bankAccount").asText()).isEqualTo("00017");
        assertConsistent(12, 2);
    }

    @Test
    void automaticNumbersRespectManualCodesAndDeletedHistoryAfter999() throws Exception {
        String prefix = "XM-" + Year.now() + "-";
        String manual = """
                {"projectName":"桥梁工程","projectCode":"%s999","budgetAmount":1,"managerName":"张工"}
                """.formatted(prefix);
        ok(post(PROJECTS).content(manual));
        error(post(PROJECTS).content(manual), 409, 40901);
        String auto = """
                {"projectName":"桥梁工程","budgetAmount":1,"managerName":"张工"}
                """;
        var next = ok(post(PROJECTS).content(auto));
        assertThat(next.get("projectCode").asText()).isEqualTo(prefix + "1000");
        jdbc.update("UPDATE project_info SET deleted = 1 WHERE id = ?", next.get("id").asLong());
        assertThat(ok(post(PROJECTS).content(auto)).get("projectCode").asText()).isEqualTo(prefix + "1001");
        assertConsistent(12, 2);
    }

    @Test
    void draftEditSignAndSupplement() throws Exception {
        var draft = ok(post(CONTRACTS).content("""
                {"projectId":2,"counterpartyId":3,"contractName":"勘察","originalAmount":1200,
                 "maxPayRatio":90,"status":"ACTIVE","paidAmount":99,"changeAmount":99,"createdBy":"王工"}
                """));
        String no = draft.get("contractNo").asText();
        assertThat(no).isEqualTo("HT-" + Year.now() + (Year.now().getValue() == 2026 ? "-004" : "-001"));
        String path = CONTRACTS + "/" + draft.get("id");
        assertThat(draft.get("status").asText()).isEqualTo("DRAFT");
        money(draft, "paidAmount", "0");
        money(draft, "frozenAmount", "0");
        money(draft, "changeAmount", "0");
        money(draft, "currentAmount", "1200");

        var edited = ok(put(path).content("""
                {"contractName":"勘察合同","originalAmount":1000.01,"maxPayRatio":50,"startDate":"2026-12-25"}
                """));
        money(edited, "currentAmount", "1000.01");
        money(edited, "maxPayAmount", "500.01");
        money(project("XM-2026-002"), "contractedAmount", "0");
        var page = ok(get(CONTRACTS).param("projectId", "2").param("counterpartyId", "3")
                .param("contractNo", no).param("contractName", "勘察").param("status", "DRAFT"));
        assertThat(page.get("total").asInt()).isOne();
        assertThat(page.at("/rows/0/counterpartyName").asText()).isEqualTo("湖北楚天工程监理有限公司");
        assertThat(page.at("/rows/0/projectCode").asText()).isEqualTo("XM-2026-002");

        var signed = ok(post(path + "/activate").content("""
                {"operator":"陈工","signDate":"2026-12-20"}
                """));
        assertThat(signed.get("status").asText()).isEqualTo("ACTIVE");
        assertThat(signed.get("signDate").asText()).isEqualTo("2026-12-20");
        assertThat(signed.get("version").asInt()).isEqualTo(2);
        money(project("XM-2026-002"), "contractedAmount", "1000.01");
        var sign = ok(get(LEDGERS).param("projectId", "2").param("contractId", draft.get("id").asText())
                .param("contractNo", no).param("bizType", "CONTRACT_SIGN"));
        assertThat(sign.get("total").asInt()).isOne();
        assertThat(sign.at("/rows/0/operator").asText()).isEqualTo("陈工");
        assertThat(sign.at("/rows/0/contractName").asText()).isEqualTo("勘察合同");
        money(sign.at("/rows/0"), "beforeAvailable", "0");
        money(sign.at("/rows/0"), "afterAvailable", "1000.01");
        error(put(path).content("{\"contractName\":\"禁止修改\"}"), 409, 40904);
        error(post(path + "/activate"), 409, 40904);

        var pending = ok(submit(draft.get("id").asLong(), "SUPPLEMENT", "200.03"));
        assertThat(pending.get("status").asText()).isEqualTo("PENDING");
        assertThat(pending.get("changeNo").asText()).startsWith("BG-" + Year.now() + "-");
        var matches = ok(get(CHANGES).param("contractId", draft.get("id").asText())
                .param("keyword", "复测").param("status", "PENDING"));
        assertThat(matches.get("total").asInt()).isOne();
        assertThat(matches.at("/rows/0/contractNo").asText()).isEqualTo(no);
        var approved = ok(post(CHANGES + "/" + pending.get("id") + "/approve")
                .content("{\"approver\":\"周工\",\"comment\":\"同意\"}"));
        assertThat(approved.get("status").asText()).isEqualTo("APPROVED");
        assertThat(approved.get("approvedAt").isTextual()).isTrue();
        money(approved, "beforeAmount", "1000.01");
        money(approved, "afterAmount", "1200.04");
        var detail = ok(get(path));
        money(detail.get("contract"), "currentAmount", "1200.04");
        money(detail.get("contract"), "changeAmount", "200.03");
        money(project("XM-2026-002"), "contractedAmount", "1200.04");
        assertThat(detail.at("/changes/0/id")).isEqualTo(pending.get("id"));
        assertThat(detail.at("/ledgers/0/bizType").asText()).isEqualTo("CHANGE_APPROVE");
        assertThat(detail.at("/ledgers/0/bizNo")).isEqualTo(pending.get("changeNo"));
        money(detail.at("/ledgers/0"), "beforeAvailable", "1000.01");
        money(detail.at("/ledgers/0"), "afterAvailable", "1200.04");
        assertThat(detail.get("approvals").size()).isEqualTo(2);
        assertThat(detail.at("/approvals/0/action").asText()).isEqualTo("APPROVE");
        assertThat(detail.at("/approvals/0/comment").asText()).isEqualTo("同意");
        assertThat(detail.at("/approvals/1/action").asText()).isEqualTo("SUBMIT");
        assertThat(detail.at("/approvals/1/fromStatus").asText()).isEqualTo("DRAFT");
        assertConsistent(14, 3);
    }

    @Test
    void deductionCannotCrossPaidPlusFrozenAtSubmissionOrApproval() throws Exception {
        // 合同 1 现价 1150 万、已付 400 万、冻结 200 万（合计 600 万）、最高支付比例 85%。
        // 允许核减后的最小现价为 7,058,823.53（85% 上限恰为 6,000,000.00），最大核减额为 4,441,176.47。
        error(submit(1, "DEDUCT", "4441176.48"), 409, 40905);
        var first = ok(submit(1, "DEDUCT", "4441176.47"));
        var second = ok(submit(1, "DEDUCT", "-0.01"));
        money(first, "changeAmount", "-4441176.47");
        money(second, "changeAmount", "-0.01");
        ok(post(CHANGES + "/" + first.get("id") + "/approve"));
        error(post(CHANGES + "/" + second.get("id") + "/approve"), 409, 40905);
        error(post(CHANGES + "/" + first.get("id") + "/approve"), 409, 40904);
        var detail = ok(get(CONTRACTS + "/1"));
        money(detail.get("contract"), "currentAmount", "7058823.53");
        money(detail.get("contract"), "availableAmount", "1058823.53");
        var entry = detail.at("/ledgers/0");
        money(entry, "beforePaid", "4000000");
        money(entry, "afterPaid", "4000000");
        money(entry, "beforeFrozen", "2000000");
        money(entry, "afterFrozen", "2000000");
        money(entry, "beforeAvailable", "5500000");
        money(entry, "afterAvailable", "1058823.53");
        assertThat(detail.at("/changes/0/status").asText()).isEqualTo("PENDING");
        assertConsistent(13, 2);
    }

    @Test
    void approvalRebasesOnLatestAmountAndRejectionOnlyAddsTrace() throws Exception {
        var a = ok(submit(2, "VISA", "10"));
        var b = ok(submit(2, "SUPPLEMENT", "20"));
        ok(post(CHANGES + "/" + a.get("id") + "/approve"));
        var approved = ok(post(CHANGES + "/" + b.get("id") + "/approve"));
        money(approved, "beforeAmount", "5000010");
        money(approved, "afterAmount", "5000030");
        var c = ok(submit(2, "DEDUCT", "30"));
        String path = CHANGES + "/" + c.get("id");
        var rejected = ok(post(path + "/reject").content("{\"approver\":\"张工\",\"comment\":\"依据不足\"}"));
        assertThat(rejected.get("status").asText()).isEqualTo("REJECTED");
        error(post(path + "/approve"), 409, 40904);
        var detail = ok(get(CONTRACTS + "/2"));
        money(detail.get("contract"), "currentAmount", "5000030");
        money(project("XM-2026-001"), "contractedAmount", "16500030");
        assertThat(detail.at("/approvals/0/action").asText()).isEqualTo("REJECT");
        assertThat(detail.at("/approvals/0/toStatus").asText()).isEqualTo("REJECTED");
        assertThat(detail.at("/approvals/0/comment").asText()).isEqualTo("依据不足");
        assertConsistent(14, 2);
    }

    @Test
    void validatesArgumentsAndAllowsEmptyActivationBody() throws Exception {
        error(post(PROJECTS).content("""
                {"projectName":"预算测试","managerName":"张工","budgetAmount":-0.01}
                """), 400, 40001);
        error(get(LEDGERS).param("page", "0"), 400, 40001);
        error(get(CONTRACTS + "/999999"), 404, 40401);
        error(put(CONTRACTS + "/3").content("{\"originalAmount\":0}"), 400, 40001);
        error(put(CONTRACTS + "/3").content("{\"maxPayRatio\":100.01}"), 400, 40001);
        error(put(CONTRACTS + "/3").content("{\"counterpartyId\":999999}"), 404, 40401);
        error(submit(3, "VISA", "15"), 409, 40904);
        var signed = ok(post(CONTRACTS + "/3/activate"));
        assertThat(signed.get("signDate").asText()).isEqualTo(LocalDate.now().toString());
        assertConsistent(13, 3);
    }

    @Test
    void stablePaginationAndApprovalScope() throws Exception {
        var page = ok(get(LEDGERS).param("page", "2").param("size", "1"));
        assertThat(page.get("total").asInt()).isEqualTo(12);
        assertThat(page.get("rows").size()).isOne();
        assertThat(page.at("/rows/0/ledgerNo").asText()).isEqualTo("LS-2026-011");
        var detail = ok(get(CONTRACTS + "/2"));
        assertThat(detail.get("approvals").size()).isEqualTo(3);
        for (var approval : detail.get("approvals")) {
            assertThat(approval.get("bizNo").asText()).isEqualTo("FK-2026-003");
        }
        assertConsistent(12, 2);
    }

    @Test
    void reportsBrokenChainClosingBalanceAndProjectTotals() throws Exception {
        jdbc.update("UPDATE fund_ledger SET before_paid = 1 WHERE ledger_no = 'LS-2026-003'");
        jdbc.update("UPDATE fund_ledger SET after_available = 1 WHERE ledger_no = 'LS-2026-012'");
        jdbc.update("UPDATE project_info SET contracted_amount = 1, paid_amount = 1 WHERE id = 2");
        var report = ok(get(LEDGERS + "/reconcile"));
        assertThat(report.get("consistent").asBoolean()).isFalse();
        assertThat(report.get("issues").toString()).contains("LS-2026-003", "HT-2026-001",
                "XM-2026-002 已签额", "XM-2026-002 实付额");
    }

    private MockHttpServletRequestBuilder submit(long contractId, String type, String amount) {
        return post(CHANGES).content("""
                {"contractId":%d,"changeType":"%s","changeAmount":%s,"reason":"现场复测","applicant":"李工"}
                """.formatted(contractId, type, amount));
    }

    private JsonNode project(String code) throws Exception {
        return ok(get(PROJECTS).param("projectCode", code)).at("/rows/0");
    }

    private JsonNode ok(MockHttpServletRequestBuilder request) throws Exception {
        var response = mvc.perform(request.contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk()).andExpect(jsonPath("$.success").value(true))
                .andReturn().getResponse();
        return json.readTree(response.getContentAsByteArray()).get("data");
    }

    private void error(MockHttpServletRequestBuilder request, int statusCode, int code) throws Exception {
        mvc.perform(request.contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().is(statusCode)).andExpect(jsonPath("$.code").value(code))
                .andExpect(jsonPath("$.success").value(false));
    }

    private void money(JsonNode data, String field, String expected) {
        assertThat(new BigDecimal(data.get(field).asText())).as(field).isEqualByComparingTo(expected);
    }

    private void assertConsistent(int ledgers, int contracts) throws Exception {
        var report = ok(get(LEDGERS + "/reconcile"));
        assertThat(report.get("issues").toString()).isEqualTo("[]");
        assertThat(report.get("consistent").asBoolean()).isTrue();
        assertThat(report.get("totalLedgers").asInt()).isEqualTo(ledgers);
        assertThat(report.get("checkedContracts").asInt()).isEqualTo(contracts);
    }
}
