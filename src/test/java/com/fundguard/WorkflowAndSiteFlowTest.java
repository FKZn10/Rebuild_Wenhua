package com.fundguard;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fundguard.workflow.port.WorkflowEnginePort;
import com.fundguard.workflow.port.WorkflowEnginePort.StartCommand;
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
import java.util.Map;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:workflow_site_flow;MODE=MySQL;DATABASE_TO_LOWER=TRUE;LOCK_TIMEOUT=10000",
        "spring.datasource.hikari.maximum-pool-size=16"
})
@AutoConfigureMockMvc
@ActiveProfiles("local")
class WorkflowAndSiteFlowTest {

    private static final String LOGIN = "/api/v1/auth/login";
    private static final String WF = "/api/v1/workflows";
    private static final String SITE = "/api/v1/site";

    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper json;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private WorkflowEnginePort workflowEngine;

    @Test
    void parallelAllConcurrentLastSignersGenerateExactlyOneNextStepTaskAndAuditPush() throws Exception {
        String admin = login("admin");
        String audit = login("audit");
        String finance = login("finance");
        String leader = login("leader");
        String operator = login("operator");

        // 使用独立测试 bizType 避免干扰业务域回调，复用 WF_CONTRACT_SIGN（第1步三方并行全签，≥50万第2步校领导终审）
        var started = workflowEngine.start(new StartCommand(
                "WF_CONTRACT_SIGN", "WF_TEST_PARALLEL", 9001L, "TEST-CON-001",
                "并发末签并行会签验证", 1L, new BigDecimal("600000.00"),
                "1002", "林青（合同经办）", true, List.of("OPERATOR")
        ));
        assertThat(started.instanceNo()).matches("LC-\\d{4}-\\d{3,}");

        var detail = ok(get(WF + "/instances/" + started.instanceId()).header("Authorization", admin));
        assertThat(detail.get("tasks")).hasSize(3);
        long adminTaskId = taskIdByRole(detail, "ADMIN", "PENDING");
        long auditTaskId = taskIdByRole(detail, "AUDIT", "PENDING");
        long financeTaskId = taskIdByRole(detail, "FINANCE", "PENDING");

        // 越权角色尝试审批他人待办 -> 40301
        error(post(WF + "/tasks/" + adminTaskId + "/approve")
                .header("Authorization", operator)
                .content("{\"comment\":\"越权测试\"}"), 40301);

        // 先由审计法务签字，步骤1仍未完成
        var afterAudit = ok(post(WF + "/tasks/" + auditTaskId + "/approve")
                .header("Authorization", audit)
                .content("{\"comment\":\"审计核对无误\"}"));
        assertThat(afterAudit.at("/instance/status").asText()).isEqualTo("RUNNING");
        assertThat(afterAudit.at("/instance/currentStep").asInt()).isEqualTo(1);
        assertThat(countTasks(afterAudit, 2, "PENDING")).isZero();

        // 基建与财务 2 个线程并发末签：必须均成功且仅生成 1 份第 2 步校领导待办
        var barrier = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            Future<Integer> f1 = pool.submit(() -> {
                barrier.await(10, TimeUnit.SECONDS);
                var res = mvc.perform(post(WF + "/tasks/" + adminTaskId + "/approve")
                                .header("Authorization", admin)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"comment\":\"基建同意\"}"))
                        .andReturn().getResponse();
                return json.readTree(res.getContentAsByteArray()).get("code").asInt();
            });
            Future<Integer> f2 = pool.submit(() -> {
                barrier.await(10, TimeUnit.SECONDS);
                var res = mvc.perform(post(WF + "/tasks/" + financeTaskId + "/approve")
                                .header("Authorization", finance)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"comment\":\"财务同意\"}"))
                        .andReturn().getResponse();
                return json.readTree(res.getContentAsByteArray()).get("code").asInt();
            });
            assertThat(List.of(f1.get(20, TimeUnit.SECONDS), f2.get(20, TimeUnit.SECONDS)))
                    .containsExactly(200, 200);
        }

        var afterParallel = ok(get(WF + "/instances/" + started.instanceId()).header("Authorization", admin));
        assertThat(afterParallel.at("/instance/status").asText()).isEqualTo("RUNNING");
        assertThat(afterParallel.at("/instance/currentStep").asInt()).isEqualTo(2);
        assertThat(countTasks(afterParallel, 2, "PENDING")).isEqualTo(1);

        // 校领导终审通过 -> 流程完结并自动写入 AUDIT_PUSH 发件箱
        long leaderTaskId = taskIdByRole(afterParallel, "LEADER", "PENDING");
        var finished = ok(post(WF + "/tasks/" + leaderTaskId + "/approve")
                .header("Authorization", leader)
                .content("{\"comment\":\"同意签发\"}"));
        assertThat(finished.at("/instance/status").asText()).isEqualTo("APPROVED");
        assertThat(finished.at("/instance/finishedAt").isTextual()).isTrue();
        assertThat(finished.at("/instance/auditPushStatus").asText()).isEqualTo("PENDING");

        Integer auditOutboxCount = jdbc.queryForObject("""
                SELECT COUNT(*) FROM outbox_event
                WHERE aggregate_type = 'WF_TEST_PARALLEL' AND aggregate_id = '9001' AND event_type = 'AUDIT_PUSH'
                """, Integer.class);
        assertThat(auditOutboxCount).isEqualTo(1);

        // 抄送列表与已读标记
        var ccList = ok(get(WF + "/cc").header("Authorization", operator));
        long ccId = -1;
        for (var cc : ccList) {
            if (cc.get("instanceId").asLong() == started.instanceId()) {
                ccId = cc.get("id").asLong();
                assertThat(cc.get("readFlag").asInt()).isEqualTo(0);
            }
        }
        assertThat(ccId).isPositive();
        var marked = ok(post(WF + "/cc/" + ccId + "/read").header("Authorization", operator));
        assertThat(marked.get("readFlag").asInt()).isEqualTo(1);
    }

    @Test
    void singleVetoRejectCancelsAllSiblingPendingTasks() throws Exception {
        String admin = login("admin");
        String audit = login("audit");
        String finance = login("finance");

        var started = workflowEngine.start(new StartCommand(
                "WF_CONTRACT_SIGN", "WF_TEST_VETO", 9002L, "TEST-VETO-001",
                "一票否决测试流程", 1L, new BigDecimal("600000.00"),
                "1002", "林青（合同经办）", false, List.of()
        ));
        var detail = ok(get(WF + "/instances/" + started.instanceId()).header("Authorization", admin));
        long adminTaskId = taskIdByRole(detail, "ADMIN", "PENDING");
        long auditTaskId = taskIdByRole(detail, "AUDIT", "PENDING");
        long financeTaskId = taskIdByRole(detail, "FINANCE", "PENDING");

        var rejected = ok(post(WF + "/tasks/" + auditTaskId + "/reject")
                .header("Authorization", audit)
                .content("{\"comment\":\"违约责任条款缺失，一票否决\"}"));
        assertThat(rejected.at("/instance/status").asText()).isEqualTo("REJECTED");
        assertThat(taskStatusById(rejected, auditTaskId)).isEqualTo("REJECTED");
        assertThat(taskStatusById(rejected, adminTaskId)).isEqualTo("CANCELED");
        assertThat(taskStatusById(rejected, financeTaskId)).isEqualTo("CANCELED");

        // 同级已被取消的任务不可再审批
        error(post(WF + "/tasks/" + adminTaskId + "/approve")
                .header("Authorization", admin)
                .content("{\"comment\":\"尝试补签\"}"), 40904);
        error(post(WF + "/tasks/" + financeTaskId + "/approve")
                .header("Authorization", finance)
                .content("{\"comment\":\"尝试补签\"}"), 40904);
    }

    @Test
    void editableFieldsWhitelistBlocksUnauthorizedFieldMutations() throws Exception {
        String audit = login("audit");
        String admin = login("admin");

        // WF_CONTRACT_CHANGE 20万 -> 第1步 AUDIT(可填 assessedAmount,needAuditConfirm)，第2步 ADMIN+FINANCE(无字段权限)
        var started = workflowEngine.start(new StartCommand(
                "WF_CONTRACT_CHANGE", "WF_TEST_FIELDS", 9003L, "TEST-CHG-001",
                "字段白名单拦截验证", 1L, new BigDecimal("200000.00"),
                "1002", "林青（合同经办）", false, List.of()
        ));
        var detail = ok(get(WF + "/instances/" + started.instanceId()).header("Authorization", audit));
        long auditTaskId = taskIdByRole(detail, "AUDIT", "PENDING");

        // 越权字段 -> 40301
        error(post(WF + "/tasks/" + auditTaskId + "/approve")
                .header("Authorization", audit)
                .content(json.writeValueAsString(Map.of(
                        "comment", "非法改金额",
                        "fieldValues", Map.of("originalAmount", 999999)
                ))), 40301);

        // 白名单字段 -> 200 且保存 payload
        var step2 = ok(post(WF + "/tasks/" + auditTaskId + "/approve")
                .header("Authorization", audit)
                .content(json.writeValueAsString(Map.of(
                        "comment", "核定测算金额18万",
                        "fieldValues", Map.of("assessedAmount", 180000, "needAuditConfirm", 1)
                ))));
        assertThat(step2.at("/instance/currentStep").asInt()).isEqualTo(2);

        long adminTaskId = taskIdByRole(step2, "ADMIN", "PENDING");
        // 第2步 editableFields 为空，传任何字段都必须拦截 40301
        error(post(WF + "/tasks/" + adminTaskId + "/approve")
                .header("Authorization", admin)
                .content(json.writeValueAsString(Map.of(
                        "comment", "越权改字段",
                        "fieldValues", Map.of("assessedAmount", 100000)
                ))), 40301);
    }

    @Test
    void temporaryCommunicationSuspendsMainTaskUntilAllCoordinationsReplied() throws Exception {
        String admin = login("admin");
        String audit = login("audit");
        String finance = login("finance");
        String operator = login("operator");

        var started = workflowEngine.start(new StartCommand(
                "WF_SITE_ENTRY", "WF_TEST_COMM", 9004L, "TEST-COMM-001",
                "临时沟通挂起与解挂验证", 1L, BigDecimal.ZERO,
                "1002", "林青（合同经办）", false, List.of()
        ));
        var detail = ok(get(WF + "/instances/" + started.instanceId()).header("Authorization", admin));
        long adminTaskId = taskIdByRole(detail, "ADMIN", "PENDING");

        // 发起向 AUDIT 和 FINANCE 的临时沟通
        var commDetail = ok(post(WF + "/tasks/" + adminTaskId + "/communicate")
                .header("Authorization", admin)
                .content("{\"targetRoles\":[\"AUDIT\",\"FINANCE\"],\"comment\":\"请确认特种作业保险与预算归口\"}"));
        assertThat(taskStatusById(commDetail, adminTaskId)).isEqualTo("COMMUNICATING");
        assertThat(commDetail.get("coordinations")).hasSize(2);

        // 主任务挂起期间不允许直接审批 -> 40904
        error(post(WF + "/tasks/" + adminTaskId + "/approve")
                .header("Authorization", admin)
                .content("{\"comment\":\"强行通过\"}"), 40904);

        long auditCoordId = coordIdByRole(commDetail, "AUDIT");
        long financeCoordId = coordIdByRole(commDetail, "FINANCE");

        // 校验待反馈列表
        assertThat(ok(get(WF + "/coordinations/pending").header("Authorization", audit))
                .findValuesAsText("id")).contains(String.valueOf(auditCoordId));
        // 非目标角色不可代回复 -> 40301
        error(post(WF + "/coordinations/" + auditCoordId + "/reply")
                .header("Authorization", operator)
                .content("{\"feedbackComment\":\"越权回复\"}"), 40301);

        // 审计先回复 -> 财务未回复，主任务仍保持 COMMUNICATING
        var auditReplied = ok(post(WF + "/coordinations/" + auditCoordId + "/reply")
                .header("Authorization", audit)
                .content("{\"feedbackComment\":\"保险保单已核验有效\"}"));
        assertThat(auditReplied.get("status").asText()).isEqualTo("REPLIED");
        var midDetail = ok(get(WF + "/instances/" + started.instanceId()).header("Authorization", admin));
        assertThat(taskStatusById(midDetail, adminTaskId)).isEqualTo("COMMUNICATING");

        // 财务最后回复 -> 主任务自动解挂恢复 PENDING
        ok(post(WF + "/coordinations/" + financeCoordId + "/reply")
                .header("Authorization", finance)
                .content("{\"feedbackComment\":\"经费归口无误\"}"));
        var resumedDetail = ok(get(WF + "/instances/" + started.instanceId()).header("Authorization", admin));
        assertThat(taskStatusById(resumedDetail, adminTaskId)).isEqualTo("PENDING");

        // 解挂后正常审批通过
        var done = ok(post(WF + "/tasks/" + adminTaskId + "/approve")
                .header("Authorization", admin)
                .content("{\"comment\":\"沟通确认完毕，准予通过\"}"));
        assertThat(done.at("/instance/status").asText()).isEqualTo("APPROVED");
    }

    @Test
    void returnToPreviousReopensPriorStepAndReturnToInitiatorClosesInstance() throws Exception {
        String audit = login("audit");
        String admin = login("admin");

        // WF_CONTRACT_CHANGE 5万(<10万): 第1步 AUDIT -> 第2步 ADMIN
        var started = workflowEngine.start(new StartCommand(
                "WF_CONTRACT_CHANGE", "WF_TEST_RETURN", 9005L, "TEST-RET-001",
                "退回上一节点与退回发起人验证", 1L, new BigDecimal("50000.00"),
                "1002", "林青（合同经办）", false, List.of()
        ));
        var d1 = ok(get(WF + "/instances/" + started.instanceId()).header("Authorization", audit));
        long step1Task1 = taskIdByRole(d1, "AUDIT", "PENDING");

        // 首节点不可退回上一节点 -> 40904
        error(post(WF + "/tasks/" + step1Task1 + "/return")
                .header("Authorization", audit)
                .content("{\"returnTarget\":\"PREVIOUS\",\"comment\":\"无上一步\"}"), 40904);

        // 第1步通过 -> 进入第2步 ADMIN
        var d2 = ok(post(WF + "/tasks/" + step1Task1 + "/approve")
                .header("Authorization", audit)
                .content("{\"comment\":\"初核通过\"}"));
        assertThat(d2.at("/instance/currentStep").asInt()).isEqualTo(2);
        long step2Task1 = taskIdByRole(d2, "ADMIN", "PENDING");

        // 第2步退回上一节点 -> 流程仍 RUNNING，回到第1步并生成新的 AUDIT 待办
        var afterPrev = ok(post(WF + "/tasks/" + step2Task1 + "/return")
                .header("Authorization", admin)
                .content("{\"returnTarget\":\"PREVIOUS\",\"comment\":\"请补充单价分析表\"}"));
        assertThat(afterPrev.at("/instance/status").asText()).isEqualTo("RUNNING");
        assertThat(afterPrev.at("/instance/currentStep").asInt()).isEqualTo(1);
        assertThat(taskStatusById(afterPrev, step2Task1)).isEqualTo("RETURNED");
        long step1Task2 = taskIdByRole(afterPrev, "AUDIT", "PENDING");
        assertThat(step1Task2).isNotEqualTo(step1Task1);

        // 审计补资料后重新通过 -> 再次到达第2步
        var d3 = ok(post(WF + "/tasks/" + step1Task2 + "/approve")
                .header("Authorization", audit)
                .content("{\"comment\":\"已补单价分析\"}"));
        long step2Task2 = taskIdByRole(d3, "ADMIN", "PENDING");

        // 第2步退回发起人 -> 流程置 RETURNED 完结
        var afterInit = ok(post(WF + "/tasks/" + step2Task2 + "/return")
                .header("Authorization", admin)
                .content("{\"returnTarget\":\"INITIATOR\",\"comment\":\"请经办人重报工程量清单\"}"));
        assertThat(afterInit.at("/instance/status").asText()).isEqualTo("RETURNED");
        assertThat(afterInit.at("/instance/finishedAt").isTextual()).isTrue();
    }

    @Test
    void siteEntryIdCardMaskingAdminUnmaskAndPermitApproval() throws Exception {
        String admin = login("admin");
        String operator = login("operator");

        // 1. 经办人申报入校，包含完整 18 位身份证号
        var createdEntry = ok(post(SITE + "/entries")
                .header("Authorization", operator)
                .content("""
                        {
                          "projectId": 1,
                          "contractId": 1,
                          "contractorName": "武汉光谷建工集团有限公司",
                          "siteLeader": "陈工",
                          "leaderPhone": "13800138000",
                          "workLocation": "博学楼四层机电井",
                          "planPeriod": "2026-05-01 至 2026-06-30",
                          "workSummary": "桥架敷设与强电配管施工",
                          "workers": [
                            {
                              "name": "张三",
                              "gender": "男",
                              "idCard": "420111199203155678",
                              "trade": "电工",
                              "phone": "13900139000",
                              "plateNo": "鄂A·12345"
                            }
                          ]
                        }
                        """));
        long entryId = createdEntry.get("id").asLong();
        long entryWfId = createdEntry.get("wfInstanceId").asLong();
        assertThat(createdEntry.get("applyNo").asText()).matches("RX-\\d{4}-\\d{3,}");
        assertThat(createdEntry.get("status").asText()).isEqualTo("PENDING");
        assertThat(createdEntry.at("/workers/0/idCard").asText()).isEqualTo("420111********5678");

        // 经办人即便传 unmask=true 也必须强制脱敏
        var operatorList = ok(get(SITE + "/entries")
                .param("unmask", "true")
                .header("Authorization", operator));
        assertThat(findEntryWorkerIdCard(operatorList, entryId)).isEqualTo("420111********5678");

        // 管理员默认查询仍脱敏
        var adminDefaultList = ok(get(SITE + "/entries").header("Authorization", admin));
        assertThat(findEntryWorkerIdCard(adminDefaultList, entryId)).isEqualTo("420111********5678");

        // 仅管理员且 unmask=true 返回身份证原文
        var adminUnmaskedList = ok(get(SITE + "/entries")
                .param("unmask", "true")
                .header("Authorization", admin));
        assertThat(findEntryWorkerIdCard(adminUnmaskedList, entryId)).isEqualTo("420111199203155678");

        // 管理员审批入校流程 -> 回调自动置入校申请单 APPROVED
        var wfDetail = ok(get(WF + "/instances/" + entryWfId).header("Authorization", admin));
        long taskId = taskIdByRole(wfDetail, "ADMIN", "PENDING");
        ok(post(WF + "/tasks/" + taskId + "/approve")
                .header("Authorization", admin)
                .content("{\"comment\":\"安全交底核验通过，准予入校\"}"));

        var approvedEntries = ok(get(SITE + "/entries")
                .param("status", "APPROVED")
                .header("Authorization", admin));
        assertThat(approvedEntries.findValuesAsText("id")).contains(String.valueOf(entryId));

        // 2. 动火许可申请并审批通过
        var permit = ok(post(SITE + "/permits")
                .header("Authorization", operator)
                .content("""
                        {
                          "projectId": 1,
                          "contractId": 1,
                          "permitType": "HOT_WORK",
                          "applyUnit": "武汉光谷建工集团有限公司",
                          "location": "博学楼屋面管道井",
                          "hazardLevel": "二级动火",
                          "planStart": "2026-05-05",
                          "planEnd": "2026-05-06",
                          "leaderName": "王强",
                          "leaderPhone": "13971002233",
                          "content": "屋面冷媒铜管焊接，配置干粉灭火器2具"
                        }
                        """));
        assertThat(permit.get("permitNo").asText()).matches("XK-\\d{4}-\\d{3,}");
        long permitWfId = permit.get("wfInstanceId").asLong();
        var permitWf = ok(get(WF + "/instances/" + permitWfId).header("Authorization", admin));
        ok(post(WF + "/tasks/" + taskIdByRole(permitWf, "ADMIN", "PENDING") + "/approve")
                .header("Authorization", admin)
                .content("{\"comment\":\"动火措施落实到位，同意签发\"}"));
        var approvedPermits = ok(get(SITE + "/permits")
                .param("permitType", "HOT_WORK")
                .param("status", "APPROVED")
                .header("Authorization", admin));
        assertThat(approvedPermits.findValuesAsText("id")).contains(permit.get("id").asText());
    }

    @Test
    void completionAcceptanceThreePartyCountersignAndHazardClosure() throws Exception {
        String admin = login("admin");
        String operator = login("operator");
        String audit = login("audit");
        String finance = login("finance");

        // 发起关联修缮单 #1 的工程竣工联合验收
        var acceptance = ok(post(SITE + "/acceptances")
                .header("Authorization", operator)
                .content("""
                        {
                          "projectId": 2,
                          "contractId": 3,
                          "repairId": 1,
                          "acceptanceDate": "2026-08-20",
                          "scopeSummary": "红枫学生公寓1-4栋配电增容与空调专线竣工联合验收"
                        }
                        """));
        long accId = acceptance.get("id").asLong();
        long wfId = acceptance.get("wfInstanceId").asLong();
        assertThat(acceptance.get("acceptanceNo").asText()).matches("YS-\\d{4}-\\d{3,}");
        assertThat(acceptance.get("status").asText()).isEqualTo("PENDING");
        assertThat(acceptance.get("hazardClosed").asInt()).isEqualTo(0);

        // 验收未通过前禁止销项 -> 40904
        error(post(SITE + "/acceptances/" + accId + "/close-hazard")
                .header("Authorization", operator), 40904);

        // 三方并行会签（ADMIN / AUDIT / FINANCE）
        var wfDetail = ok(get(WF + "/instances/" + wfId).header("Authorization", admin));
        assertThat(wfDetail.get("tasks")).hasSize(3);
        long adminTask = taskIdByRole(wfDetail, "ADMIN", "PENDING");
        long auditTask = taskIdByRole(wfDetail, "AUDIT", "PENDING");
        long financeTask = taskIdByRole(wfDetail, "FINANCE", "PENDING");

        // 基建处审批并填写白名单字段 conclusion & rectifications
        ok(post(WF + "/tasks/" + adminTask + "/approve")
                .header("Authorization", admin)
                .content(json.writeValueAsString(Map.of(
                        "comment", "现场满负荷试运行正常，验收合格",
                        "fieldValues", Map.of(
                                "conclusion", "PASS",
                                "rectifications", "1栋配电间标识牌已补齐并复验合格"
                        )
                ))));

        // 审计处尝试修改非白名单字段 -> 40301
        error(post(WF + "/tasks/" + auditTask + "/approve")
                .header("Authorization", audit)
                .content(json.writeValueAsString(Map.of(
                        "comment", "越权修改状态",
                        "fieldValues", Map.of("hazardClosed", 1)
                ))), 40301);

        // 审计处、财务处依次会签通过
        ok(post(WF + "/tasks/" + auditTask + "/approve")
                .header("Authorization", audit)
                .content("{\"comment\":\"竣工资料及工程量复核无误\"}"));
        var finalWf = ok(post(WF + "/tasks/" + financeTask + "/approve")
                .header("Authorization", finance)
                .content("{\"comment\":\"财务决算资料齐全，同意验收\"}"));
        assertThat(finalWf.at("/instance/status").asText()).isEqualTo("APPROVED");

        // 确认竣工验收单已自动同步为 APPROVED + PASS + rectifications
        var accList = ok(get(SITE + "/acceptances")
                .param("projectId", "2")
                .param("status", "APPROVED")
                .header("Authorization", admin));
        JsonNode matchedAcc = null;
        for (var item : accList) {
            if (item.get("id").asLong() == accId) {
                matchedAcc = item;
                break;
            }
        }
        assertThat(matchedAcc).isNotNull();
        assertThat(matchedAcc.get("conclusion").asText()).isEqualTo("PASS");
        assertThat(matchedAcc.get("rectifications").asText()).isEqualTo("1栋配电间标识牌已补齐并复验合格");

        // 验收通过后执行修缮隐患销项 -> 验收单 hazardClosed=1 且 repair_report #1 置 CLOSED
        var closed = ok(post(SITE + "/acceptances/" + accId + "/close-hazard")
                .header("Authorization", operator));
        assertThat(closed.get("hazardClosed").asInt()).isEqualTo(1);

        String repairStatus = jdbc.queryForObject("SELECT status FROM repair_report WHERE id = 1", String.class);
        Object closedAt = jdbc.queryForObject("SELECT closed_at FROM repair_report WHERE id = 1", Object.class);
        assertThat(repairStatus).isEqualTo("CLOSED");
        assertThat(closedAt).isNotNull();
    }

    /* ==================== 测试辅助方法 ==================== */

    private String login(String username) throws Exception {
        var user = ok(post(LOGIN).content("{\"username\":\"" + username + "\",\"password\":\"password123\"}"));
        return "Bearer " + user.get("token").asText();
    }

    private JsonNode ok(MockHttpServletRequestBuilder request) throws Exception {
        var response = mvc.perform(request.contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.success").value(true))
                .andReturn().getResponse();
        return json.readTree(response.getContentAsByteArray()).get("data");
    }

    private void error(MockHttpServletRequestBuilder request, int expectedCode) throws Exception {
        mvc.perform(request.contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().is(expectedCode / 100))
                .andExpect(jsonPath("$.code").value(expectedCode))
                .andExpect(jsonPath("$.success").value(false));
    }

    private long taskIdByRole(JsonNode detail, String role, String status) {
        List<Long> ids = new ArrayList<>();
        for (var task : detail.get("tasks")) {
            if (role.equals(task.get("assigneeRole").asText()) && status.equals(task.get("status").asText())) {
                ids.add(task.get("id").asLong());
            }
        }
        assertThat(ids).as("task for role=%s status=%s", role, status).isNotEmpty();
        return ids.getLast();
    }

    private String taskStatusById(JsonNode detail, long taskId) {
        for (var task : detail.get("tasks")) {
            if (task.get("id").asLong() == taskId) {
                return task.get("status").asText();
            }
        }
        throw new AssertionError("未找到任务 id=" + taskId);
    }

    private long countTasks(JsonNode detail, int stepOrder, String status) {
        long count = 0;
        for (var task : detail.get("tasks")) {
            if (task.get("stepOrder").asInt() == stepOrder && status.equals(task.get("status").asText())) {
                count++;
            }
        }
        return count;
    }

    private long coordIdByRole(JsonNode detail, String targetRole) {
        for (var coord : detail.get("coordinations")) {
            if (targetRole.equals(coord.get("targetRole").asText())) {
                return coord.get("id").asLong();
            }
        }
        throw new AssertionError("未找到沟通记录 targetRole=" + targetRole);
    }

    private String findEntryWorkerIdCard(JsonNode entries, long entryId) {
        for (var entry : entries) {
            if (entry.get("id").asLong() == entryId) {
                return entry.at("/workers/0/idCard").asText();
            }
        }
        throw new AssertionError("未找到入校申请 id=" + entryId);
    }
}
