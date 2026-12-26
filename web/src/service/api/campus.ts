import { apiRequest, type PageResult } from '../request';
import type { ContractChangeVO, ContractVO, CounterpartyVO, PaymentApplyVO, ProjectSummaryVO } from './fundGuard';

/* ==================== 1. 会签引擎与待办中心（后端 A） ==================== */

export interface WfNodeVO {
  id: number;
  definitionId: number;
  stepOrder: number;
  nodeCode: string;
  nodeName: string;
  approvalMode: 'SERIAL' | 'PARALLEL_ALL' | 'OR_ANY';
  assigneeRoles: string;
  minAmount: number | null;
  maxAmount: number | null;
  editableFields: string | null;
  allowCoordination: number;
  allowReturn: number;
}

export interface WfDefinitionVO {
  id: number;
  code: string;
  name: string;
  bizType: string;
  version: number;
  active: number;
  description: string | null;
  nodes: WfNodeVO[];
}

export interface WfInstanceVO {
  id: number;
  instanceNo: string;
  definitionId: number;
  definitionCode: string;
  bizType: string;
  bizId: number;
  bizNo: string;
  title: string;
  projectId: number | null;
  amount: number;
  status: 'RUNNING' | 'APPROVED' | 'REJECTED' | 'RETURNED' | 'WITHDRAWN' | 'VOIDED';
  currentStep: number;
  currentNodeName: string | null;
  initiatorId: string;
  initiatorName: string;
  needAuditPush: number;
  auditPushStatus: string;
  createdAt: string;
  finishedAt: string | null;
}

export interface WfTaskVO {
  id: number;
  instanceId: number;
  instanceNo?: string;
  bizType?: string;
  bizId?: number;
  bizNo?: string;
  title?: string;
  amount?: number;
  initiatorName?: string;
  instanceStatus?: string;
  nodeId: number;
  stepOrder: number;
  nodeCode: string;
  nodeName: string;
  approvalMode: 'SERIAL' | 'PARALLEL_ALL' | 'OR_ANY';
  assigneeRole: string;
  assigneeUserId: string | null;
  assigneeName: string | null;
  status: 'PENDING' | 'COMMUNICATING' | 'APPROVED' | 'REJECTED' | 'RETURNED' | 'CANCELED';
  actionComment: string | null;
  editableFields: string | null;
  fieldPayload: string | null;
  readFlag: number;
  createdAt: string;
  handledAt: string | null;
}

export interface WfCoordinationVO {
  id: number;
  instanceId: number;
  parentTaskId: number;
  bizNo: string;
  title: string;
  requesterUserId: string;
  requesterName: string;
  targetRole: string;
  targetUserId: string | null;
  targetName: string | null;
  requestComment: string;
  feedbackComment: string | null;
  status: 'PENDING' | 'REPLIED' | 'CANCELED';
  createdAt: string;
  repliedAt: string | null;
}

export interface WfCcVO {
  id: number;
  instanceId: number;
  bizType: string;
  bizNo: string;
  title: string;
  senderName: string;
  receiverRole: string;
  receiverUserId: string | null;
  receiverName: string | null;
  readFlag: number;
  createdAt: string;
  readAt: string | null;
}

export interface WfInstanceDetailVO {
  instance: WfInstanceVO;
  nodes: WfNodeVO[];
  tasks: WfTaskVO[];
  coordinations: WfCoordinationVO[];
  ccs: WfCcVO[];
}

export const fetchWfDefinitionsApi = () => apiRequest<WfDefinitionVO[]>('/api/v1/workflows/definitions');

export const updateWfNodeApi = (
  nodeId: number,
  body: {
    approvalMode?: string;
    assigneeRoles?: string;
    minAmount?: number | null;
    maxAmount?: number | null;
    editableFields?: string | null;
  }
) => apiRequest<WfNodeVO>(`/api/v1/workflows/nodes/${nodeId}`, { method: 'PUT', body });

export const fetchWfInstancesApi = (params?: Record<string, any>) =>
  apiRequest<PageResult<WfInstanceVO>>('/api/v1/workflows/instances', { params: { page: 1, size: 50, ...params } });

export const fetchWfInstanceDetailApi = (id: number) =>
  apiRequest<WfInstanceDetailVO>(`/api/v1/workflows/instances/${id}`);

export const fetchWfInstanceByBizApi = (bizType: string, bizId: number) =>
  apiRequest<WfInstanceDetailVO | null>('/api/v1/workflows/instances/by-biz', { params: { bizType, bizId } });

export const fetchTodoTasksApi = (params?: Record<string, any>) =>
  apiRequest<WfTaskVO[]>('/api/v1/workflows/tasks/todo', { params });

export const fetchDoneTasksApi = (params?: Record<string, any>) =>
  apiRequest<WfTaskVO[]>('/api/v1/workflows/tasks/done', { params });

export const fetchSentInstancesApi = (params?: Record<string, any>) =>
  apiRequest<WfInstanceVO[]>('/api/v1/workflows/tasks/sent', { params });

export const fetchPendingCoordinationsApi = (params?: Record<string, any>) =>
  apiRequest<WfCoordinationVO[]>('/api/v1/workflows/coordinations/pending', { params });

export const fetchDoneCoordinationsApi = (params?: Record<string, any>) =>
  apiRequest<WfCoordinationVO[]>('/api/v1/workflows/coordinations/done', { params });

export const fetchCcListApi = (params?: Record<string, any>) =>
  apiRequest<WfCcVO[]>('/api/v1/workflows/cc', { params });

export const markCcReadApi = (id: number) =>
  apiRequest<WfCcVO>(`/api/v1/workflows/cc/${id}/read`, { method: 'POST' });

export const approveWfTaskApi = (
  taskId: number,
  body: { comment?: string; fieldValues?: Record<string, any>; ccRoles?: string[] }
) => apiRequest<WfInstanceDetailVO>(`/api/v1/workflows/tasks/${taskId}/approve`, { method: 'POST', body });

export const rejectWfTaskApi = (taskId: number, body: { comment?: string }) =>
  apiRequest<WfInstanceDetailVO>(`/api/v1/workflows/tasks/${taskId}/reject`, { method: 'POST', body });

export const returnWfTaskApi = (
  taskId: number,
  body: { returnTarget: 'PREVIOUS' | 'INITIATOR'; comment?: string }
) => apiRequest<WfInstanceDetailVO>(`/api/v1/workflows/tasks/${taskId}/return`, { method: 'POST', body });

export const communicateWfTaskApi = (taskId: number, body: { targetRoles: string[]; comment: string }) =>
  apiRequest<WfInstanceDetailVO>(`/api/v1/workflows/tasks/${taskId}/communicate`, { method: 'POST', body });

export const replyCoordinationApi = (coordId: number, body: { feedbackComment: string }) =>
  apiRequest<WfCoordinationVO>(`/api/v1/workflows/coordinations/${coordId}/reply`, { method: 'POST', body });

export const voidWfInstanceApi = (id: number, body: { comment?: string }) =>
  apiRequest<WfInstanceDetailVO>(`/api/v1/workflows/instances/${id}/void`, { method: 'POST', body });

export const reassignWfTaskApi = (id: number, body: { taskId: number; targetRole: string; comment?: string }) =>
  apiRequest<WfInstanceDetailVO>(`/api/v1/workflows/instances/${id}/reassign`, { method: 'POST', body });

export const pushWfAuditApi = (id: number) =>
  apiRequest<WfInstanceVO>(`/api/v1/workflows/instances/${id}/push-audit`, { method: 'POST' });

/* ==================== 2. 施工过程管理（后端 A） ==================== */

export interface SiteWorkerItem {
  name: string;
  gender: string;
  idCard: string;
  trade: string;
  phone: string;
  plateNo?: string;
}

export interface SiteEntryVO {
  id: number;
  applyNo: string;
  projectId: number;
  projectName?: string;
  contractId: number;
  contractNo?: string;
  contractorName: string;
  siteLeader: string;
  leaderPhone: string;
  workLocation: string;
  planPeriod: string;
  workSummary: string;
  workers: SiteWorkerItem[];
  status: string;
  wfInstanceId: number | null;
  applicant: string;
  createdAt: string;
}

export interface SitePermitVO {
  id: number;
  permitNo: string;
  projectId: number;
  projectName?: string;
  contractId: number;
  contractNo?: string;
  permitType: 'START_WORK' | 'HOT_WORK' | 'TEMP_POWER_WATER';
  applyUnit: string;
  location: string;
  hazardLevel: string | null;
  planStart: string;
  planEnd: string | null;
  leaderName: string;
  leaderPhone: string;
  content: string;
  status: string;
  wfInstanceId: number | null;
  applicant: string;
  createdAt: string;
}

export interface CompletionAcceptanceVO {
  id: number;
  acceptanceNo: string;
  projectId: number;
  projectName?: string;
  contractId: number;
  contractNo?: string;
  contractName?: string;
  repairId: number | null;
  acceptanceDate: string;
  scopeSummary: string;
  rectifications: string | null;
  conclusion: 'PENDING' | 'PASS' | 'RECTIFY';
  hazardClosed: number;
  status: string;
  wfInstanceId: number | null;
  applicant: string;
  createdAt: string;
}

export const fetchSiteEntriesApi = (params?: Record<string, any>) =>
  apiRequest<SiteEntryVO[]>('/api/v1/site/entries', { params });

export const createSiteEntryApi = (body: {
  projectId: number;
  contractId: number;
  contractorName: string;
  siteLeader: string;
  leaderPhone: string;
  workLocation: string;
  planPeriod: string;
  workSummary: string;
  workers: SiteWorkerItem[];
}) => apiRequest<SiteEntryVO>('/api/v1/site/entries', { method: 'POST', body });

export const fetchSitePermitsApi = (params?: Record<string, any>) =>
  apiRequest<SitePermitVO[]>('/api/v1/site/permits', { params });

export const createSitePermitApi = (body: {
  projectId: number;
  contractId: number;
  permitType: 'START_WORK' | 'HOT_WORK' | 'TEMP_POWER_WATER';
  applyUnit: string;
  location: string;
  hazardLevel?: string;
  planStart: string;
  planEnd?: string;
  leaderName: string;
  leaderPhone: string;
  content: string;
}) => apiRequest<SitePermitVO>('/api/v1/site/permits', { method: 'POST', body });

export const fetchAcceptancesApi = (params?: Record<string, any>) =>
  apiRequest<CompletionAcceptanceVO[]>('/api/v1/site/acceptances', { params });

export const createAcceptanceApi = (body: {
  projectId: number;
  contractId: number;
  repairId?: number | null;
  acceptanceDate: string;
  scopeSummary: string;
  rectifications?: string;
}) => apiRequest<CompletionAcceptanceVO>('/api/v1/site/acceptances', { method: 'POST', body });

export const closeAcceptanceHazardApi = (id: number) =>
  apiRequest<CompletionAcceptanceVO>(`/api/v1/site/acceptances/${id}/close-hazard`, { method: 'POST' });

/* ==================== 3. 修缮立项、采购、经费台账、结算与项目看板（后端 B） ==================== */

export interface RepairReportVO {
  id: number;
  reportNo: string;
  title: string;
  buildingName: string;
  locationDetail: string | null;
  reporterDept: string;
  reporterName: string;
  reporterPhone: string | null;
  estimatedAmount: number;
  description: string;
  routeType: 'PENDING_TRIAGE' | 'WARRANTY' | 'MINOR_REPAIR' | 'FORMAL_PROJECT';
  triageRemark: string | null;
  linkedContractId: number | null;
  linkedProjectId: number | null;
  status: 'OPEN' | 'IN_PROGRESS' | 'CLOSED';
  closeRemark?: string | null;
  closedAt: string | null;
  createdAt: string;
}

export interface ProcurementVO {
  id: number;
  procNo: string;
  projectId: number;
  projectName?: string;
  title: string;
  procMethod: 'OPEN_TENDER' | 'COMPETITIVE_NEGOTIATION' | 'FRAMEWORK' | 'DIRECT';
  winnerCounterpartyId: number;
  winnerName?: string;
  dealAmount: number;
  dealDate: string;
  docRef: string | null;
  remark: string | null;
  status: 'COMPLETED' | 'CONTRACTED';
  createdBy: string;
  createdAt: string;
}

export interface BudgetLedgerRowVO {
  projectId: number;
  projectCode: string;
  projectName: string;
  fundYear: number;
  fundCode: string | null;
  fundName: string | null;
  fundSource: string;
  buildingName: string | null;
  budgetAmount: number;
  contractedAmount: number;
  appliedAmount: number;
  frozenAmount: number;
  paidAmount: number;
  remainingBudget: number;
}

export interface BudgetDetailVO {
  summary: BudgetLedgerRowVO;
  contracts: ContractVO[];
  payments: PaymentApplyVO[];
}

export interface ProjectSettlementVO {
  id: number;
  settlementNo: string;
  projectId: number;
  projectName?: string;
  contractId: number;
  contractNo?: string;
  contractName?: string;
  acceptanceId: number | null;
  submittedAmount: number;
  prelimAmount: number | null;
  approvedAmount: number | null;
  deductAmount?: number | null;
  deductRate?: number | null;
  retentionRate: number;
  retentionAmount: number;
  retentionDueDate: string | null;
  auditFeedback: string | null;
  needAuditPush: number;
  auditPushStatus: string;
  status: 'SUBMITTED' | 'PRELIM_DONE' | 'AUDIT_SENT' | 'APPROVED' | 'REJECTED';
  wfInstanceId: number | null;
  applicant: string;
  createdAt: string;
  approvedAt: string | null;
}

export interface ProjectBoardVO {
  project: ProjectSummaryVO;
  repairs: RepairReportVO[];
  procurements: ProcurementVO[];
  counterparties: CounterpartyVO[];
  contracts: ContractVO[];
  changes: ContractChangeVO[];
  payments: PaymentApplyVO[];
  siteEntries: SiteEntryVO[];
  sitePermits: SitePermitVO[];
  acceptances: CompletionAcceptanceVO[];
  settlements: ProjectSettlementVO[];
}

export const fetchRepairsApi = (params?: Record<string, any>) =>
  apiRequest<RepairReportVO[]>('/api/v1/repairs', { params });

export const createRepairApi = (body: {
  title: string;
  buildingName: string;
  locationDetail?: string;
  reporterDept: string;
  reporterName: string;
  reporterPhone?: string;
  estimatedAmount: number;
  description: string;
}) => apiRequest<RepairReportVO>('/api/v1/repairs', { method: 'POST', body });

export const triageRepairApi = (
  id: number,
  body: {
    routeType: 'WARRANTY' | 'MINOR_REPAIR' | 'FORMAL_PROJECT';
    triageRemark?: string;
    linkedContractId?: number | null;
    projectName?: string;
    budgetAmount?: number;
    fundCode?: string;
    fundName?: string;
    fundSource?: string;
    managerName?: string;
  }
) => apiRequest<RepairReportVO>(`/api/v1/repairs/${id}/triage`, { method: 'POST', body });

export const closeRepairApi = (id: number, body?: { closeRemark?: string }) =>
  apiRequest<RepairReportVO>(`/api/v1/repairs/${id}/close`, { method: 'POST', body: body || {} });

export const fetchProcurementsApi = (params?: Record<string, any>) =>
  apiRequest<ProcurementVO[]>('/api/v1/procurements', { params });

export const createProcurementApi = (body: {
  projectId: number;
  title: string;
  procMethod: 'OPEN_TENDER' | 'COMPETITIVE_NEGOTIATION' | 'FRAMEWORK' | 'DIRECT';
  winnerCounterpartyId: number;
  dealAmount: number;
  dealDate: string;
  docRef?: string;
  remark?: string;
}) => apiRequest<ProcurementVO>('/api/v1/procurements', { method: 'POST', body });

export const fetchBudgetLedgerApi = (params?: Record<string, any>) =>
  apiRequest<BudgetLedgerRowVO[]>('/api/v1/projects/budget-ledger', { params });

export const fetchBudgetDetailsApi = (projectId: number) =>
  apiRequest<BudgetDetailVO>(`/api/v1/projects/${projectId}/budget-details`);

export const fetchProjectBoardApi = (projectId: number) =>
  apiRequest<ProjectBoardVO>(`/api/v1/projects/${projectId}/board`);

export const fetchSettlementsApi = (params?: Record<string, any>) =>
  apiRequest<ProjectSettlementVO[]>('/api/v1/settlements', { params });

export const createSettlementApi = (body: {
  contractId: number;
  acceptanceId?: number | null;
  submittedAmount: number;
  retentionRate?: number;
  retentionDueDate?: string;
  needAuditPush?: number;
  startWorkflow?: boolean;
}) => apiRequest<ProjectSettlementVO>('/api/v1/settlements', { method: 'POST', body });

export const pushSettlementAuditApi = (id: number, body?: { auditFeedback?: string }) =>
  apiRequest<ProjectSettlementVO>(`/api/v1/settlements/${id}/push-audit`, { method: 'POST', body: body || {} });

export const approveSettlementApi = (
  id: number,
  body: { prelimAmount?: number; approvedAmount: number; retentionRate?: number; retentionDueDate?: string; auditFeedback?: string }
) => apiRequest<ProjectSettlementVO>(`/api/v1/settlements/${id}/approve`, { method: 'POST', body });
