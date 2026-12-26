import { ref } from 'vue';
import { defineStore } from 'pinia';
import dayjs from 'dayjs';
import {
  DEMO_APPROVALS,
  DEMO_CHANGES,
  DEMO_CONTRACTS,
  DEMO_COUNTERPARTIES,
  DEMO_LEDGERS,
  DEMO_NOTICES,
  DEMO_PAYMENTS,
  DEMO_PROJECTS,
  type DemoApprovalRecord,
  type DemoContract,
  type DemoContractChange,
  type DemoCounterparty,
  type DemoFundLedger,
  type DemoPaymentApply,
  type DemoProject
} from '@/mock/fundGuardData';
import {
  activateContractApi,
  approveContractChangeApi,
  approvePaymentApi,
  createContractApi,
  createContractChangeApi,
  createPaymentApi,
  fetchContractChangesApi,
  fetchContractsApi,
  fetchCounterpartiesApi,
  fetchHealthApi,
  fetchInfraStatusApi,
  fetchLedgersApi,
  fetchOutboxEventsApi,
  fetchPaymentsApi,
  fetchProjectsApi,
  reconcileLedgersApi,
  rejectContractChangeApi,
  rejectPaymentApi,
  settlePaymentApi,
  withdrawPaymentApi,
  type InfraStatusVO,
  type LedgerReconcileVO,
  type OutboxEventVO
} from '@/service/api/fundGuard';

function nowStr() {
  return dayjs().format('YYYY-MM-DD HH:mm:ss');
}

export const useFundGuardStore = defineStore('fund-guard-store', () => {
  const backendOnline = ref(false);
  const syncing = ref(false);
  const projects = ref<DemoProject[]>(structuredClone(DEMO_PROJECTS));
  const counterparties = ref<DemoCounterparty[]>(structuredClone(DEMO_COUNTERPARTIES));
  const contracts = ref<DemoContract[]>(structuredClone(DEMO_CONTRACTS));
  const changes = ref<DemoContractChange[]>(structuredClone(DEMO_CHANGES));
  const payments = ref<DemoPaymentApply[]>(structuredClone(DEMO_PAYMENTS));
  const ledgers = ref<DemoFundLedger[]>(structuredClone(DEMO_LEDGERS));
  const approvals = ref<DemoApprovalRecord[]>(structuredClone(DEMO_APPROVALS));
  const notices = ref(structuredClone(DEMO_NOTICES));

  const reconcileInfo = ref<LedgerReconcileVO>({
    consistent: false,
    totalLedgers: 0,
    checkedContracts: 0,
    issues: ['尚未完成对账']
  });

  const outboxEvents = ref<OutboxEventVO[]>([]);
  const infraStatus = ref<InfraStatusVO>({
    redisEnabled: false,
    redisMode: 'local-fallback',
    mqEnabled: false,
    mqMode: 'local-fallback',
    pendingOutboxCount: 1,
    sentOutboxCount: 0,
    deadOutboxCount: 0
  });

  function getProjectName(projectId: number) {
    return projects.value.find(p => p.id === projectId)?.projectName || '-';
  }

  function getCounterpartyName(counterpartyId: number) {
    return counterparties.value.find(c => c.id === counterpartyId)?.companyName || '-';
  }

  function getContractCap(c: DemoContract) {
    return Number(((c.currentAmount * c.maxPayRatio) / 100).toFixed(2));
  }

  function getContractAvailable(c: DemoContract) {
    return Number((c.currentAmount - c.paidAmount - c.frozenAmount).toFixed(2));
  }

  /** 与 Spring Boot 后端实时同步全部业务数据 */
  async function syncFromBackend(): Promise<boolean> {
    if (syncing.value) return backendOnline.value;
    syncing.value = true;
    try {
      await fetchHealthApi();
      backendOnline.value = true;
      const [projRes, partyRes, conRes, chgRes, payRes, ledRes, recRes, outboxRes, infraRes] = await Promise.allSettled([
        fetchProjectsApi(),
        fetchCounterpartiesApi(),
        fetchContractsApi(),
        fetchContractChangesApi(),
        fetchPaymentsApi(),
        fetchLedgersApi(),
        reconcileLedgersApi(),
        fetchOutboxEventsApi(),
        fetchInfraStatusApi()
      ]);

      if (projRes.status === 'fulfilled' && projRes.value?.rows) {
        projects.value = projRes.value.rows.map(p => ({
          id: p.id,
          projectCode: p.projectCode,
          projectName: p.projectName,
          budgetAmount: Number(p.budgetAmount),
          contractedAmount: Number(p.contractedAmount),
          paidAmount: Number(p.paidAmount),
          managerName: p.managerName,
          createdAt: p.createdAt || ''
        }));
      }

      if (partyRes.status === 'fulfilled' && partyRes.value?.rows) {
        counterparties.value = partyRes.value.rows.map(c => ({
          id: c.id,
          creditCode: c.creditCode,
          companyName: c.companyName,
          partyType: (c.partyType as DemoCounterparty['partyType']) || 'CONTRACTOR',
          bankName: c.bankName || '',
          bankAccount: c.bankAccount || '',
          contactName: c.contactName || '',
          contactPhone: c.contactPhone || ''
        }));
      }

      if (conRes.status === 'fulfilled' && conRes.value?.rows) {
        contracts.value = conRes.value.rows.map(c => ({
          id: c.id,
          contractNo: c.contractNo,
          contractName: c.contractName,
          projectId: c.projectId,
          counterpartyId: c.counterpartyId,
          originalAmount: Number(c.originalAmount),
          changeAmount: Number(c.changeAmount),
          currentAmount: Number(c.currentAmount),
          frozenAmount: Number(c.frozenAmount),
          paidAmount: Number(c.paidAmount),
          maxPayRatio: Number(c.maxPayRatio),
          signDate: c.signDate,
          startDate: c.startDate || '',
          endDate: c.endDate || '',
          status: c.status,
          createdBy: c.createdBy,
          createdAt: c.createdAt || ''
        }));
      }

      if (chgRes.status === 'fulfilled' && chgRes.value?.rows) {
        changes.value = chgRes.value.rows.map(ch => ({
          id: ch.id,
          changeNo: ch.changeNo,
          contractId: ch.contractId,
          contractNo: ch.contractNo || contracts.value.find(c => c.id === ch.contractId)?.contractNo || '',
          contractName: ch.contractName || contracts.value.find(c => c.id === ch.contractId)?.contractName || '',
          changeType: ch.changeType,
          changeAmount: Number(ch.changeAmount),
          beforeAmount: Number(ch.beforeAmount),
          afterAmount: Number(ch.afterAmount),
          reason: ch.reason,
          status: ch.status,
          applicant: ch.applicant,
          approver: ch.approver,
          approvedAt: ch.approvedAt,
          createdAt: ch.createdAt || ''
        }));
      }

      if (payRes.status === 'fulfilled' && payRes.value?.rows) {
        payments.value = payRes.value.rows.map(p => ({
          id: p.id,
          paymentNo: p.applyNo,
          idempotencyKey: p.idempotencyKey,
          contractId: p.contractId,
          contractNo: p.contractNo || contracts.value.find(c => c.id === p.contractId)?.contractNo || '',
          contractName: p.contractName || contracts.value.find(c => c.id === p.contractId)?.contractName || '',
          projectId: p.projectId,
          projectName: p.projectName || getProjectName(p.projectId),
          counterpartyName: p.counterpartyName || getCounterpartyName(p.counterpartyId || 0),
          payStage: p.payStage,
          applyAmount: Number(p.applyAmount),
          invoiceNo: p.invoiceNo,
          title: p.remark || `${p.applyNo} 付款申请`,
          status: p.status,
          applicant: p.applicant,
          approver: p.approver,
          approveRemark: p.approveRemark,
          approvedAt: p.approvedAt,
          paidAt: p.paidAt,
          voucherNo: p.voucherNo,
          applyDate: (p.createdAt || '').slice(0, 10)
        }));
      }

      if (ledRes.status === 'fulfilled' && ledRes.value?.rows) {
        // 后端按 created_at DESC 返回，前端 ledger 页会反转或直接展示，这里统一按正序存储（最新在末尾）
        ledgers.value = [...ledRes.value.rows].reverse().map(l => ({
          id: l.id,
          ledgerNo: l.ledgerNo,
          projectId: l.projectId,
          contractId: l.contractId,
          contractNo: l.contractNo || contracts.value.find(c => c.id === l.contractId)?.contractNo || '',
          bizType: l.bizType as DemoFundLedger['bizType'],
          bizNo: l.bizNo,
          deltaAmount: Number(l.deltaAmount),
          beforeFrozen: Number(l.beforeFrozen),
          afterFrozen: Number(l.afterFrozen),
          beforePaid: Number(l.beforePaid),
          afterPaid: Number(l.afterPaid),
          beforeAvailable: Number(l.beforeAvailable),
          afterAvailable: Number(l.afterAvailable),
          operator: l.operator,
          remark: l.remark || '',
          createdAt: l.createdAt || ''
        }));
      }

      if (recRes.status === 'fulfilled' && recRes.value) {
        reconcileInfo.value = recRes.value;
      }

      if (outboxRes.status === 'fulfilled' && outboxRes.value?.rows) {
        outboxEvents.value = outboxRes.value.rows;
      }

      if (infraRes.status === 'fulfilled' && infraRes.value) {
        infraStatus.value = infraRes.value;
      }

      const failed = [projRes, partyRes, conRes, chgRes, payRes, ledRes, recRes, outboxRes, infraRes].some(
        result => result.status === 'rejected'
      );
      if (failed) window.$message?.warning('部分业务数据未能刷新，请稍后重试');
      return !failed;
    } catch {
      backendOnline.value = false;
      return false;
    } finally {
      syncing.value = false;
    }
  }

  function nextLedgerNo() {
    const seq = String(ledgers.value.length + 1).padStart(3, '0');
    return `LS-2026-${seq}`;
  }

  function recalcProjectTotals(projectId: number) {
    const proj = projects.value.find(p => p.id === projectId);
    if (!proj) return;
    const activeContracts = contracts.value.filter(c => c.projectId === projectId && c.status !== 'DRAFT');
    proj.contractedAmount = activeContracts.reduce((sum, c) => sum + c.currentAmount, 0);
    proj.paidAmount = activeContracts.reduce((sum, c) => sum + c.paidAmount, 0);
  }

  /** 新增草稿合同 */
  async function createContract(payload: {
    contractName: string;
    projectId: number;
    counterpartyId: number;
    originalAmount: number;
    maxPayRatio: number;
    startDate?: string;
    endDate?: string;
    createdBy: string;
  }) {
    if (backendOnline.value) {
      try {
        const res = await createContractApi(payload);
        await syncFromBackend();
        return { ok: true, message: `合同草稿 ${res.contractNo} 创建成功` };
      } catch (e: any) {
        return { ok: false, message: e?.message || '创建合同失败' };
      }
    }
    const no = `HT-2026-${String(contracts.value.length + 1).padStart(3, '0')}`;
    contracts.value.push({
      id: contracts.value.length + 1,
      contractNo: no,
      contractName: payload.contractName,
      projectId: payload.projectId,
      counterpartyId: payload.counterpartyId,
      originalAmount: payload.originalAmount,
      changeAmount: 0,
      currentAmount: payload.originalAmount,
      frozenAmount: 0,
      paidAmount: 0,
      maxPayRatio: payload.maxPayRatio,
      signDate: null,
      startDate: payload.startDate || dayjs().format('YYYY-MM-DD'),
      endDate: payload.endDate || dayjs().add(1, 'year').format('YYYY-MM-DD'),
      status: 'DRAFT',
      createdBy: payload.createdBy,
      createdAt: nowStr()
    });
    return { ok: true, message: `合同草稿 ${no} 创建成功（本地模式）` };
  }

  /** 合同激活生效（DRAFT -> ACTIVE） */
  async function activateContract(contractId: number, operator: string) {
    if (backendOnline.value) {
      try {
        const res = await activateContractApi(contractId, { operator });
        await syncFromBackend();
        return { ok: true, message: `合同 ${res.contractNo} 已签约生效，项目已签总额已同步` };
      } catch (e: any) {
        return { ok: false, message: e?.message || '合同生效失败' };
      }
    }
    const c = contracts.value.find(item => item.id === contractId);
    if (!c) return { ok: false, message: '合同不存在' };
    if (c.status !== 'DRAFT') return { ok: false, message: '仅草稿合同可执行签约生效' };
    c.status = 'ACTIVE';
    c.signDate = dayjs().format('YYYY-MM-DD');
    recalcProjectTotals(c.projectId);
    ledgers.value.push({
      id: ledgers.value.length + 1,
      ledgerNo: nextLedgerNo(),
      projectId: c.projectId,
      contractId: c.id,
      contractNo: c.contractNo,
      bizType: 'CONTRACT_SIGN',
      bizNo: c.contractNo,
      deltaAmount: c.currentAmount,
      beforeFrozen: 0,
      afterFrozen: 0,
      beforePaid: 0,
      afterPaid: 0,
      beforeAvailable: 0,
      afterAvailable: c.currentAmount,
      operator,
      remark: `${c.contractName} 签约生效`,
      createdAt: nowStr()
    });
    return { ok: true, message: `合同 ${c.contractNo} 已签约生效，项目已签总额已同步` };
  }

  /** 提交合同变更签证（含核减防下穿校验） */
  async function applyContractChange(payload: {
    contractId: number;
    changeType: 'VISA' | 'SUPPLEMENT' | 'DEDUCT';
    changeAmount: number;
    reason: string;
    applicant: string;
  }) {
    if (backendOnline.value) {
      try {
        const res = await createContractChangeApi(payload);
        await syncFromBackend();
        return { ok: true, message: `变更单 ${res.changeNo} 已提交审批` };
      } catch (e: any) {
        return { ok: false, message: e?.message || '变更提交失败' };
      }
    }
    const c = contracts.value.find(item => item.id === payload.contractId);
    if (!c) return { ok: false, message: '合同不存在' };
    if (c.status !== 'ACTIVE') return { ok: false, message: '仅执行中的合同允许发起变更签证' };

    const signedDelta = payload.changeType === 'DEDUCT' ? -Math.abs(payload.changeAmount) : Math.abs(payload.changeAmount);
    const afterAmount = Number((c.currentAmount + signedDelta).toFixed(2));
    const occupied = c.paidAmount + c.frozenAmount;
    if (afterAmount < occupied) {
      return {
        ok: false,
        message: `防下穿拦截：变更后合同额 ¥${afterAmount.toLocaleString()} 低于已付+冻结额 ¥${occupied.toLocaleString()}！`
      };
    }

    const changeNo = `BG-2026-${String(changes.value.length + 1).padStart(3, '0')}`;
    changes.value.unshift({
      id: changes.value.length + 1,
      changeNo,
      contractId: c.id,
      contractNo: c.contractNo,
      contractName: c.contractName,
      changeType: payload.changeType,
      changeAmount: signedDelta,
      beforeAmount: c.currentAmount,
      afterAmount,
      reason: payload.reason,
      status: 'PENDING',
      applicant: payload.applicant,
      approver: null,
      approvedAt: null,
      createdAt: nowStr()
    });
    return { ok: true, message: `变更单 ${changeNo} 已提交审批` };
  }

  /** 审批通过合同变更签证 */
  async function approveContractChange(changeId: number, approver: string, comment = '同意变更生效') {
    if (backendOnline.value) {
      try {
        const res = await approveContractChangeApi(changeId, { approver, comment });
        await syncFromBackend();
        return { ok: true, message: `变更单 ${res.changeNo} 已审批生效` };
      } catch (e: any) {
        return { ok: false, message: e?.message || '变更审批失败' };
      }
    }
    const ch = changes.value.find(item => item.id === changeId);
    if (!ch || ch.status !== 'PENDING') return { ok: false, message: '仅待审变更单可审批' };
    const c = contracts.value.find(item => item.id === ch.contractId)!;
    const afterAmount = Number((c.currentAmount + ch.changeAmount).toFixed(2));
    if (afterAmount < c.paidAmount + c.frozenAmount) {
      return { ok: false, message: '防下穿拦截：变更后金额低于已付+冻结额' };
    }
    const beforeAvail = getContractAvailable(c);
    ch.beforeAmount = c.currentAmount;
    ch.afterAmount = afterAmount;
    ch.status = 'APPROVED';
    ch.approver = approver;
    ch.approvedAt = nowStr();
    c.changeAmount = Number((c.changeAmount + ch.changeAmount).toFixed(2));
    c.currentAmount = afterAmount;
    recalcProjectTotals(c.projectId);
    ledgers.value.push({
      id: ledgers.value.length + 1,
      ledgerNo: nextLedgerNo(),
      projectId: c.projectId,
      contractId: c.id,
      contractNo: c.contractNo,
      bizType: 'CHANGE_APPROVE',
      bizNo: ch.changeNo,
      deltaAmount: ch.changeAmount,
      beforeFrozen: c.frozenAmount,
      afterFrozen: c.frozenAmount,
      beforePaid: c.paidAmount,
      afterPaid: c.paidAmount,
      beforeAvailable: beforeAvail,
      afterAvailable: getContractAvailable(c),
      operator: approver,
      remark: `${ch.changeNo}：${ch.reason}`,
      createdAt: nowStr()
    });
    return { ok: true, message: `变更单 ${ch.changeNo} 已审批生效` };
  }

  /** 驳回合同变更签证 */
  async function rejectContractChange(changeId: number, approver: string, comment = '依据不足，退回') {
    if (backendOnline.value) {
      try {
        const res = await rejectContractChangeApi(changeId, { approver, comment });
        await syncFromBackend();
        return { ok: true, message: `变更单 ${res.changeNo} 已驳回` };
      } catch (e: any) {
        return { ok: false, message: e?.message || '变更驳回失败' };
      }
    }
    const ch = changes.value.find(item => item.id === changeId);
    if (!ch || ch.status !== 'PENDING') return { ok: false, message: '仅待审变更单可驳回' };
    ch.status = 'REJECTED';
    ch.approver = approver;
    ch.approvedAt = nowStr();
    return { ok: true, message: `变更单 ${ch.changeNo} 已驳回` };
  }

  /** 新增付款申请（含幂等键 + 发票去重 + 支付上限红线校验 + 预冻结额度） */
  async function createPaymentApply(payload: {
    contractId: number;
    payStage: DemoPaymentApply['payStage'];
    applyAmount: number;
    invoiceNo: string;
    title: string;
    applicant: string;
    idempotencyKey?: string;
  }) {
    const idemKey = payload.idempotencyKey?.trim() || `pay-${payload.contractId}-${Date.now()}`;
    if (backendOnline.value) {
      try {
        const res = await createPaymentApi({
          contractId: payload.contractId,
          payStage: payload.payStage,
          applyAmount: payload.applyAmount,
          invoiceNo: payload.invoiceNo.trim() || undefined,
          remark: payload.title,
          idempotencyKey: idemKey,
          applicant: payload.applicant
        });
        await syncFromBackend();
        return {
          ok: true,
          message: `付款申请 ${res.applyNo} 已提交审批，冻结额度 ¥${Number(res.applyAmount).toLocaleString()}`
        };
      } catch (e: any) {
        return { ok: false, message: e?.message || '付款申请提交失败' };
      }
    }

    const c = contracts.value.find(item => item.id === payload.contractId);
    if (!c) return { ok: false, message: '合同不存在' };
    if (c.status !== 'ACTIVE') return { ok: false, message: '仅执行中的合同允许发起付款申请' };
    if (payload.applyAmount <= 0) return { ok: false, message: '申请金额必须大于 0' };

    const trimmedInvoice = payload.invoiceNo.trim();
    if (trimmedInvoice) {
      const dup = payments.value.find(
        p => p.invoiceNo === trimmedInvoice && p.status !== 'REJECTED' && p.status !== 'WITHDRAWN'
      );
      if (dup) {
        return { ok: false, message: `发票去重拦截：发票号 ${trimmedInvoice} 已被付款单 ${dup.paymentNo} 占用！` };
      }
    }

    const cap = getContractCap(c);
    const projected = Number((c.paidAmount + c.frozenAmount + payload.applyAmount).toFixed(2));
    if (projected > cap) {
      return {
        ok: false,
        message: `资金红线拦截：已付+冻结+本次申请 = ¥${projected.toLocaleString()}，超过支付上限 ¥${cap.toLocaleString()}（${c.maxPayRatio}%）！`
      };
    }

    const beforeFrozen = c.frozenAmount;
    const beforeAvail = getContractAvailable(c);
    c.frozenAmount = Number((c.frozenAmount + payload.applyAmount).toFixed(2));

    const paymentNo = `FK-2026-${String(payments.value.length + 1).padStart(3, '0')}`;
    payments.value.unshift({
      id: payments.value.length + 1,
      paymentNo,
      idempotencyKey: idemKey,
      contractId: c.id,
      contractNo: c.contractNo,
      contractName: c.contractName,
      projectId: c.projectId,
      projectName: getProjectName(c.projectId),
      counterpartyName: getCounterpartyName(c.counterpartyId),
      payStage: payload.payStage,
      applyAmount: payload.applyAmount,
      invoiceNo: trimmedInvoice || null,
      title: payload.title,
      status: 'PENDING',
      applicant: payload.applicant,
      approver: null,
      approveRemark: null,
      approvedAt: null,
      paidAt: null,
      voucherNo: null,
      applyDate: dayjs().format('YYYY-MM-DD')
    });

    ledgers.value.push({
      id: ledgers.value.length + 1,
      ledgerNo: nextLedgerNo(),
      projectId: c.projectId,
      contractId: c.id,
      contractNo: c.contractNo,
      bizType: 'PAY_FREEZE',
      bizNo: paymentNo,
      deltaAmount: payload.applyAmount,
      beforeFrozen,
      afterFrozen: c.frozenAmount,
      beforePaid: c.paidAmount,
      afterPaid: c.paidAmount,
      beforeAvailable: beforeAvail,
      afterAvailable: getContractAvailable(c),
      operator: payload.applicant,
      remark: `${payload.title}（申请冻结）`,
      createdAt: nowStr()
    });

    return { ok: true, message: `付款申请 ${paymentNo} 已提交审批，冻结额度 ¥${payload.applyAmount.toLocaleString()}` };
  }

  /** 审批通过（PENDING -> APPROVED，继续冻结） */
  async function approvePayment(paymentId: number, operator: string, remark = '计量资料齐全，同意支付') {
    if (backendOnline.value) {
      try {
        const res = await approvePaymentApi(paymentId, { approver: operator, comment: remark });
        await syncFromBackend();
        return { ok: true, message: `${res.applyNo} 审批通过，待财务确认拨付` };
      } catch (e: any) {
        return { ok: false, message: e?.message || '审批失败' };
      }
    }
    const p = payments.value.find(item => item.id === paymentId);
    if (!p || p.status !== 'PENDING') return { ok: false, message: '仅待审批单据可通过' };
    const c = contracts.value.find(item => item.id === p.contractId)!;
    p.status = 'APPROVED';
    p.approver = operator;
    p.approveRemark = remark;
    p.approvedAt = nowStr();
    ledgers.value.push({
      id: ledgers.value.length + 1,
      ledgerNo: nextLedgerNo(),
      projectId: c.projectId,
      contractId: c.id,
      contractNo: c.contractNo,
      bizType: 'PAY_APPROVE',
      bizNo: p.paymentNo,
      deltaAmount: 0,
      beforeFrozen: c.frozenAmount,
      afterFrozen: c.frozenAmount,
      beforePaid: c.paidAmount,
      afterPaid: c.paidAmount,
      beforeAvailable: getContractAvailable(c),
      afterAvailable: getContractAvailable(c),
      operator,
      remark: '审批通过，继续冻结等待财务拨付',
      createdAt: nowStr()
    });
    return { ok: true, message: `${p.paymentNo} 审批通过，待财务确认拨付` };
  }

  /** 审批驳回（PENDING -> REJECTED，释放冻结额度） */
  async function rejectPayment(paymentId: number, operator: string, remark = '资料不全，退回补正') {
    if (backendOnline.value) {
      try {
        const res = await rejectPaymentApi(paymentId, { approver: operator, comment: remark });
        await syncFromBackend();
        return { ok: true, message: `${res.applyNo} 已驳回，已释放冻结额度 ¥${Number(res.applyAmount).toLocaleString()}` };
      } catch (e: any) {
        return { ok: false, message: e?.message || '驳回失败' };
      }
    }
    const p = payments.value.find(item => item.id === paymentId);
    if (!p || p.status !== 'PENDING') return { ok: false, message: '仅待审批单据可驳回' };
    const c = contracts.value.find(item => item.id === p.contractId)!;
    const beforeFrozen = c.frozenAmount;
    const beforeAvail = getContractAvailable(c);
    c.frozenAmount = Number((c.frozenAmount - p.applyAmount).toFixed(2));
    p.status = 'REJECTED';
    p.approver = operator;
    p.approveRemark = remark;
    p.approvedAt = nowStr();
    ledgers.value.push({
      id: ledgers.value.length + 1,
      ledgerNo: nextLedgerNo(),
      projectId: c.projectId,
      contractId: c.id,
      contractNo: c.contractNo,
      bizType: 'PAY_UNFREEZE',
      bizNo: p.paymentNo,
      deltaAmount: p.applyAmount,
      beforeFrozen,
      afterFrozen: c.frozenAmount,
      beforePaid: c.paidAmount,
      afterPaid: c.paidAmount,
      beforeAvailable: beforeAvail,
      afterAvailable: getContractAvailable(c),
      operator,
      remark: `审批驳回释放余额：${remark}`,
      createdAt: nowStr()
    });
    return { ok: true, message: `${p.paymentNo} 已驳回，已释放冻结额度 ¥${p.applyAmount.toLocaleString()}` };
  }

  /** 申请人撤回（PENDING -> WITHDRAWN，释放冻结额度） */
  async function withdrawPayment(paymentId: number, operator: string, remark = '经办人主动撤回') {
    if (backendOnline.value) {
      try {
        const res = await withdrawPaymentApi(paymentId, { operator, comment: remark });
        await syncFromBackend();
        return { ok: true, message: `${res.applyNo} 已撤回，冻结额度已释放` };
      } catch (e: any) {
        return { ok: false, message: e?.message || '撤回失败' };
      }
    }
    const p = payments.value.find(item => item.id === paymentId);
    if (!p || p.status !== 'PENDING') return { ok: false, message: '仅待审批单据可撤回' };
    const c = contracts.value.find(item => item.id === p.contractId)!;
    const beforeFrozen = c.frozenAmount;
    const beforeAvail = getContractAvailable(c);
    c.frozenAmount = Number((c.frozenAmount - p.applyAmount).toFixed(2));
    p.status = 'WITHDRAWN';
    p.approveRemark = remark;
    ledgers.value.push({
      id: ledgers.value.length + 1,
      ledgerNo: nextLedgerNo(),
      projectId: c.projectId,
      contractId: c.id,
      contractNo: c.contractNo,
      bizType: 'PAY_UNFREEZE',
      bizNo: p.paymentNo,
      deltaAmount: p.applyAmount,
      beforeFrozen,
      afterFrozen: c.frozenAmount,
      beforePaid: c.paidAmount,
      afterPaid: c.paidAmount,
      beforeAvailable: beforeAvail,
      afterAvailable: getContractAvailable(c),
      operator,
      remark: `申请人撤回释放余额：${remark}`,
      createdAt: nowStr()
    });
    return { ok: true, message: `${p.paymentNo} 已撤回，冻结额度已释放` };
  }

  /** 财务拨付（APPROVED -> PAID，冻结转实付） */
  async function settlePayment(paymentId: number, operator: string) {
    if (backendOnline.value) {
      try {
        const res = await settlePaymentApi(paymentId, { operator });
        await syncFromBackend();
        return { ok: true, message: `${res.applyNo} 已完成拨付（凭证 ${res.voucherNo || '-'}），冻结额已转实付` };
      } catch (e: any) {
        return { ok: false, message: e?.message || '拨付失败' };
      }
    }
    const p = payments.value.find(item => item.id === paymentId);
    if (!p || p.status !== 'APPROVED') return { ok: false, message: '仅审批通过的单据可执行付款拨付' };
    const c = contracts.value.find(item => item.id === p.contractId)!;
    const beforeFrozen = c.frozenAmount;
    const beforePaid = c.paidAmount;
    const avail = getContractAvailable(c);
    c.frozenAmount = Number((c.frozenAmount - p.applyAmount).toFixed(2));
    c.paidAmount = Number((c.paidAmount + p.applyAmount).toFixed(2));
    recalcProjectTotals(c.projectId);
    const voucherNo = `PZ-${dayjs().format('YYYYMM')}-${String(payments.value.filter(x => x.status === 'PAID').length + 1).padStart(3, '0')}`;
    p.status = 'PAID';
    p.paidAt = nowStr();
    p.voucherNo = voucherNo;
    ledgers.value.push({
      id: ledgers.value.length + 1,
      ledgerNo: nextLedgerNo(),
      projectId: c.projectId,
      contractId: c.id,
      contractNo: c.contractNo,
      bizType: 'PAY_SETTLE',
      bizNo: p.paymentNo,
      deltaAmount: p.applyAmount,
      beforeFrozen,
      afterFrozen: c.frozenAmount,
      beforePaid,
      afterPaid: c.paidAmount,
      beforeAvailable: avail,
      afterAvailable: avail,
      operator,
      remark: `财务拨付完成，凭证号 ${voucherNo}`,
      createdAt: nowStr()
    });
    return { ok: true, message: `${p.paymentNo} 已完成拨付（凭证 ${voucherNo}），冻结额已转实付` };
  }

  return {
    backendOnline,
    syncing,
    projects,
    counterparties,
    contracts,
    changes,
    payments,
    ledgers,
    approvals,
    notices,
    reconcileInfo,
    outboxEvents,
    infraStatus,
    syncFromBackend,
    getProjectName,
    getCounterpartyName,
    getContractCap,
    getContractAvailable,
    createContract,
    activateContract,
    applyContractChange,
    approveContractChange,
    rejectContractChange,
    createPaymentApply,
    approvePayment,
    rejectPayment,
    withdrawPayment,
    settlePayment
  };
});
