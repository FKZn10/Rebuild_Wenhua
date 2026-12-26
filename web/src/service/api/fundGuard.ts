import { apiRequest, type PageResult } from '../request';

/* ==================== DTO / VO 类型 ==================== */

export type CampusRole = 'ADMIN' | 'OPERATOR' | 'AUDIT' | 'FINANCE' | 'LEADER';

export interface AuthUserVO {
  userId: string;
  username: string;
  displayName: string;
  role: CampusRole;
  dept: string;
  token?: string;
}

export interface ProjectSummaryVO {
  id: number;
  projectCode: string;
  projectName: string;
  budgetAmount: number;
  contractedAmount: number;
  paidAmount: number;
  frozenAmount: number;
  availableAmount: number;
  managerName: string;
  status: string;
  fundCode?: string;
  fundName?: string;
  fundYear?: number;
  fundSource?: 'FISCAL' | 'SELF_FUNDED' | string;
  buildingName?: string;
  repairId?: number | null;
  createdAt: string;
}

export interface CounterpartyVO {
  id: number;
  creditCode: string;
  companyName: string;
  partyType: 'CONTRACTOR' | 'SUPPLIER' | 'SUPERVISOR' | 'DESIGN' | string;
  bankName?: string;
  bankAccount?: string;
  contactName?: string;
  contactPhone?: string;
  status?: string;
}

export interface ContractVO {
  id: number;
  contractNo: string;
  contractName: string;
  projectId: number;
  projectCode?: string;
  projectName?: string;
  counterpartyId: number;
  counterpartyName?: string;
  parentContractId?: number | null;
  procurementId?: number | null;
  originalAmount: number;
  changeAmount: number;
  currentAmount: number;
  frozenAmount: number;
  paidAmount: number;
  availableAmount?: number;
  maxPayRatio: number;
  maxPayAmount?: number;
  settledAmount?: number | null;
  retentionAmount?: number;
  remainingRetention?: number;
  workflowStatus?: string | null;
  retentionDueDate?: string | null;
  needAuditPush?: number;
  auditPushStatus?: string;
  wfInstanceId?: number | null;
  signDate: string | null;
  startDate: string | null;
  endDate: string | null;
  status: 'DRAFT' | 'ACTIVE' | 'COMPLETED' | 'TERMINATED' | 'CLOSED';
  version?: number;
  createdBy: string;
  createdAt: string;
}

export interface ContractChangeVO {
  id: number;
  changeNo: string;
  contractId: number;
  contractNo?: string;
  contractName?: string;
  changeType: 'VISA' | 'SUPPLEMENT' | 'DEDUCT';
  changeAmount: number;
  beforeAmount: number;
  afterAmount: number;
  isPriceVisa?: number;
  assessedAmount?: number | null;
  needAuditConfirm?: number;
  wfInstanceId?: number | null;
  reason: string;
  status: 'DRAFT' | 'PENDING' | 'APPROVED' | 'REJECTED';
  applicant: string;
  approver: string | null;
  approvedAt: string | null;
  createdAt: string;
}

export interface PaymentApplyVO {
  id: number;
  applyNo: string;
  idempotencyKey: string;
  contractId: number;
  contractNo?: string;
  contractName?: string;
  projectId: number;
  projectName?: string;
  counterpartyId?: number;
  counterpartyName?: string;
  payStage: 'ADVANCE' | 'PROGRESS' | 'SETTLEMENT' | 'RETENTION';
  applyAmount: number;
  approvedAmount?: number | null;
  deductAmount?: number;
  deductReason?: string | null;
  fundSource?: 'FISCAL' | 'SELF_FUNDED' | string;
  isSettlement?: number;
  needAuditPush?: number;
  auditPushStatus?: string;
  wfInstanceId?: number | null;
  invoiceNo: string | null;
  remark: string | null;
  status: 'DRAFT' | 'PENDING' | 'APPROVED' | 'PAID' | 'REJECTED' | 'WITHDRAWN';
  applicant: string;
  approver: string | null;
  approveRemark: string | null;
  approvedAt: string | null;
  paidAt: string | null;
  voucherNo: string | null;
  createdAt: string;
}

export interface FundLedgerVO {
  id: number;
  ledgerNo: string;
  projectId: number;
  contractId: number;
  contractNo?: string;
  contractName?: string;
  bizType: string;
  bizNo: string;
  deltaAmount: number;
  beforeFrozen: number;
  afterFrozen: number;
  beforePaid: number;
  afterPaid: number;
  beforeAvailable: number;
  afterAvailable: number;
  operator: string;
  remark: string | null;
  createdAt: string;
}

export interface ApprovalRecordVO {
  id: number;
  bizType: string;
  bizId: number;
  bizNo: string;
  action: string;
  fromStatus: string;
  toStatus: string;
  operator: string;
  comment: string | null;
  createdAt: string;
}

export interface ContractDetailVO {
  contract: ContractVO;
  changes: ContractChangeVO[];
  ledgers: FundLedgerVO[];
  approvals: ApprovalRecordVO[];
}

export interface LedgerReconcileVO {
  consistent: boolean;
  totalLedgers: number;
  checkedContracts: number;
  issues: string[];
}

export interface OutboxEventVO {
  id: number;
  eventId: string;
  aggregateType: string;
  aggregateId: string;
  eventType: string;
  payload: string | null;
  status: string;
  retryCount: number;
  nextRetryAt?: string | null;
  lastError?: string | null;
  createdAt: string;
  sentAt?: string | null;
}

export interface InfraStatusVO {
  redisEnabled: boolean;
  redisMode: string;
  mqEnabled: boolean;
  mqMode: string;
  pendingOutboxCount: number;
  sentOutboxCount: number;
  deadOutboxCount: number;
}

/* ==================== API 方法 ==================== */

export const fetchHealthApi = () => apiRequest<Record<string, any>>('/api/v1/health');

export const loginApi = (username: string, password: string) =>
  apiRequest<AuthUserVO>('/api/v1/auth/login', {
    method: 'POST',
    body: { username, password }
  });

export const fetchMeApi = () => apiRequest<AuthUserVO>('/api/v1/auth/me');

export const fetchAccountsApi = () => apiRequest<AuthUserVO[]>('/api/v1/auth/accounts');

export const fetchProjectsApi = (params?: Record<string, any>) =>
  apiRequest<PageResult<ProjectSummaryVO>>('/api/v1/projects', { params: { page: 1, size: 100, ...params } });

export const createProjectApi = (body: {
  projectCode?: string;
  projectName: string;
  budgetAmount: number;
  managerName: string;
  fundCode?: string;
  fundName?: string;
  fundYear?: number;
  fundSource?: string;
  buildingName?: string;
}) => apiRequest<ProjectSummaryVO>('/api/v1/projects', { method: 'POST', body });

export const fetchCounterpartiesApi = (params?: Record<string, any>) =>
  apiRequest<PageResult<CounterpartyVO>>('/api/v1/counterparties', { params: { page: 1, size: 100, ...params } });

export const createCounterpartyApi = (body: {
  creditCode: string;
  companyName: string;
  partyType: string;
  bankName?: string;
  bankAccount?: string;
  contactName?: string;
  contactPhone?: string;
}) => apiRequest<CounterpartyVO>('/api/v1/counterparties', { method: 'POST', body });

export const fetchContractsApi = (params?: Record<string, any>) =>
  apiRequest<PageResult<ContractVO>>('/api/v1/contracts', { params: { page: 1, size: 100, ...params } });

export const fetchContractDetailApi = (id: number) => apiRequest<ContractDetailVO>(`/api/v1/contracts/${id}`);

export const createContractApi = (body: {
  contractNo?: string;
  contractName: string;
  projectId: number;
  counterpartyId: number;
  parentContractId?: number | null;
  procurementId?: number | null;
  needAuditPush?: number;
  originalAmount: number;
  maxPayRatio: number;
  startDate?: string;
  endDate?: string;
  createdBy?: string;
}) => apiRequest<ContractVO>('/api/v1/contracts', { method: 'POST', body });

export const activateContractApi = (id: number, body?: { operator?: string; signDate?: string }) =>
  apiRequest<ContractVO>(`/api/v1/contracts/${id}/activate`, { method: 'POST', body: body || {} });

export const startContractSignApi = (id: number, body?: { comment?: string; ccRoles?: string[] }) =>
  apiRequest<ContractVO>(`/api/v1/contracts/${id}/start-sign`, { method: 'POST', body: body || {} });

export const fetchContractChangesApi = (params?: Record<string, any>) =>
  apiRequest<PageResult<ContractChangeVO>>('/api/v1/contract-changes', { params: { page: 1, size: 100, ...params } });

export const createContractChangeApi = (body: {
  contractId: number;
  changeType: 'VISA' | 'SUPPLEMENT' | 'DEDUCT';
  changeAmount: number;
  reason: string;
  isPriceVisa?: number;
  needAuditConfirm?: number;
  startWorkflow?: boolean;
  applicant?: string;
}) => apiRequest<ContractChangeVO>('/api/v1/contract-changes', { method: 'POST', body });

export const approveContractChangeApi = (id: number, body?: { approver?: string; comment?: string }) =>
  apiRequest<ContractChangeVO>(`/api/v1/contract-changes/${id}/approve`, { method: 'POST', body: body || {} });

export const rejectContractChangeApi = (id: number, body?: { approver?: string; comment?: string }) =>
  apiRequest<ContractChangeVO>(`/api/v1/contract-changes/${id}/reject`, { method: 'POST', body: body || {} });

export const fetchPaymentsApi = (params?: Record<string, any>) =>
  apiRequest<PageResult<PaymentApplyVO>>('/api/v1/payments', { params: { page: 1, size: 100, ...params } });

export const fetchPaymentDetailApi = (id: number) =>
  apiRequest<{ payment: PaymentApplyVO; approvals: ApprovalRecordVO[] }>(`/api/v1/payments/${id}`);

export const createPaymentApi = (body: {
  contractId: number;
  payStage: 'ADVANCE' | 'PROGRESS' | 'SETTLEMENT' | 'RETENTION';
  applyAmount: number;
  invoiceNo?: string;
  remark?: string;
  fundSource?: string;
  isSettlement?: number;
  needAuditPush?: number;
  startWorkflow?: boolean;
  idempotencyKey: string;
  applicant?: string;
}) => apiRequest<PaymentApplyVO>('/api/v1/payments', { method: 'POST', body });

export const assessPaymentApi = (id: number, body: { approvedAmount: number; deductReason?: string; operator?: string }) =>
  apiRequest<PaymentApplyVO>(`/api/v1/payments/${id}/assess`, { method: 'POST', body });

export const approvePaymentApi = (id: number, body?: { approver?: string; comment?: string }) =>
  apiRequest<PaymentApplyVO>(`/api/v1/payments/${id}/approve`, { method: 'POST', body: body || {} });

export const rejectPaymentApi = (id: number, body?: { approver?: string; comment?: string }) =>
  apiRequest<PaymentApplyVO>(`/api/v1/payments/${id}/reject`, { method: 'POST', body: body || {} });

export const withdrawPaymentApi = (id: number, body?: { operator?: string; comment?: string }) =>
  apiRequest<PaymentApplyVO>(`/api/v1/payments/${id}/withdraw`, { method: 'POST', body: body || {} });

export const settlePaymentApi = (id: number, body?: { operator?: string; voucherNo?: string; comment?: string }) =>
  apiRequest<PaymentApplyVO>(`/api/v1/payments/${id}/settle`, { method: 'POST', body: body || {} });

export const cancelApprovedPaymentApi = (id: number, body?: { operator?: string; comment?: string }) =>
  apiRequest<PaymentApplyVO>(`/api/v1/payments/${id}/cancel-approved`, { method: 'POST', body: body || {} });

export const fetchLedgersApi = (params?: Record<string, any>) =>
  apiRequest<PageResult<FundLedgerVO>>('/api/v1/ledgers', { params: { page: 1, size: 200, ...params } });

export const reconcileLedgersApi = () => apiRequest<LedgerReconcileVO>('/api/v1/ledgers/reconcile');

export const fetchOutboxEventsApi = (params?: Record<string, any>) =>
  apiRequest<PageResult<OutboxEventVO>>('/api/v1/outbox', { params: { page: 1, size: 50, ...params } });

export const fetchInfraStatusApi = () => apiRequest<InfraStatusVO>('/api/v1/outbox/status');

export const dispatchOutboxApi = () =>
  apiRequest<{ scanned: number; sent: number; retried: number; dead: number }>('/api/v1/outbox/dispatch', {
    method: 'POST'
  });
