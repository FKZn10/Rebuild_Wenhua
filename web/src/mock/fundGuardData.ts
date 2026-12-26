export interface DemoProject {
  id: number;
  projectCode: string;
  projectName: string;
  budgetAmount: number;
  contractedAmount: number;
  paidAmount: number;
  managerName: string;
  createdAt: string;
}

export interface DemoCounterparty {
  id: number;
  creditCode: string;
  companyName: string;
  partyType: 'CONTRACTOR' | 'SUPPLIER' | 'SUPERVISOR' | 'DESIGN' | string;
  bankName: string;
  bankAccount: string;
  contactName: string;
  contactPhone: string;
}

export interface DemoContract {
  id: number;
  contractNo: string;
  contractName: string;
  projectId: number;
  counterpartyId: number;
  originalAmount: number;
  changeAmount: number;
  currentAmount: number;
  frozenAmount: number;
  paidAmount: number;
  maxPayRatio: number;
  signDate: string | null;
  startDate: string;
  endDate: string;
  status: 'DRAFT' | 'ACTIVE' | 'COMPLETED' | 'TERMINATED' | 'CLOSED';
  createdBy: string;
  createdAt: string;
}

export interface DemoContractChange {
  id: number;
  changeNo: string;
  contractId: number;
  contractNo: string;
  contractName: string;
  changeType: 'VISA' | 'SUPPLEMENT' | 'DEDUCT';
  changeAmount: number;
  beforeAmount: number;
  afterAmount: number;
  reason: string;
  status: 'DRAFT' | 'PENDING' | 'APPROVED' | 'REJECTED';
  applicant: string;
  approver: string | null;
  approvedAt: string | null;
  createdAt: string;
}

export interface DemoPaymentApply {
  id: number;
  paymentNo: string;
  idempotencyKey: string;
  contractId: number;
  contractNo: string;
  contractName: string;
  projectId: number;
  projectName: string;
  counterpartyName: string;
  payStage: 'ADVANCE' | 'PROGRESS' | 'SETTLEMENT' | 'RETENTION';
  applyAmount: number;
  invoiceNo: string | null;
  title: string;
  status: 'DRAFT' | 'PENDING' | 'APPROVED' | 'PAID' | 'REJECTED' | 'WITHDRAWN';
  applicant: string;
  approver: string | null;
  approveRemark: string | null;
  approvedAt: string | null;
  paidAt: string | null;
  voucherNo: string | null;
  applyDate: string;
}

export interface DemoFundLedger {
  id: number;
  ledgerNo: string;
  projectId: number;
  contractId: number;
  contractNo: string;
  bizType:
    | 'CONTRACT_SIGN'
    | 'CHANGE_APPROVE'
    | 'PAY_FREEZE'
    | 'PAY_APPROVE'
    | 'PAY_UNFREEZE'
    | 'PAY_SETTLE';
  bizNo: string;
  deltaAmount: number;
  beforeFrozen: number;
  afterFrozen: number;
  beforePaid: number;
  afterPaid: number;
  beforeAvailable: number;
  afterAvailable: number;
  operator: string;
  remark: string;
  createdAt: string;
}

export interface DemoApprovalRecord {
  id: number;
  bizType: 'CONTRACT_CHANGE' | 'PAYMENT_APPLY';
  bizId: number;
  bizNo: string;
  action: 'SUBMIT' | 'APPROVE' | 'REJECT' | 'PAY';
  fromStatus: string;
  toStatus: string;
  operator: string;
  comment: string;
  createdAt: string;
}

export const DEMO_PROJECTS: DemoProject[] = [
  {
    id: 1,
    projectCode: 'XM-2026-001',
    projectName: '博学楼智慧教室与管网设施升级工程',
    budgetAmount: 50000000,
    contractedAmount: 16500000,
    paidAmount: 5000000,
    managerName: '周明',
    createdAt: '2026-01-05 09:00:00'
  },
  {
    id: 2,
    projectCode: 'XM-2026-002',
    projectName: '学生公寓配电及空调增容改造工程',
    budgetAmount: 30000000,
    contractedAmount: 0,
    paidAmount: 0,
    managerName: '许宁',
    createdAt: '2026-02-01 09:00:00'
  },
  {
    id: 3,
    projectCode: 'XM-2026-003',
    projectName: '图书馆消防与暖通空调系统改造工程',
    budgetAmount: 8000000,
    contractedAmount: 0,
    paidAmount: 0,
    managerName: '周明',
    createdAt: '2026-04-02 09:00:00'
  }
];

export const DEMO_COUNTERPARTIES: DemoCounterparty[] = [
  {
    id: 1,
    creditCode: '91421200MA00000001',
    companyName: '武汉光谷建工集团有限公司',
    partyType: 'CONTRACTOR',
    bankName: '中国建设银行武汉光谷支行',
    bankAccount: '000000000000000001',
    contactName: '刘工',
    contactPhone: '027-87590001'
  },
  {
    id: 2,
    creditCode: '91421200MA00000002',
    companyName: '湖北华电智慧电气有限公司',
    partyType: 'SUPPLIER',
    bankName: '中国工商银行武汉关山支行',
    bankAccount: '000000000000000002',
    contactName: '陈工',
    contactPhone: '027-87590002'
  },
  {
    id: 3,
    creditCode: '91421200MA00000003',
    companyName: '湖北楚天工程监理有限公司',
    partyType: 'SUPERVISOR',
    bankName: '招商银行武汉东湖支行',
    bankAccount: '000000000000000003',
    contactName: '张工',
    contactPhone: '027-87590003'
  },
  {
    id: 4,
    creditCode: '91420100MA00000004',
    companyName: '武汉中南建筑设计院有限公司',
    partyType: 'DESIGN',
    bankName: '中国银行武汉鲁巷支行',
    bankAccount: '000000000000000004',
    contactName: '赵工',
    contactPhone: '027-87590004'
  }
];

export const DEMO_CONTRACTS: DemoContract[] = [
  {
    id: 1,
    contractNo: 'HT-2026-001',
    contractName: '博学楼智慧教室及管网改造施工合同',
    projectId: 1,
    counterpartyId: 1,
    originalAmount: 10000000,
    changeAmount: 1500000,
    currentAmount: 11500000,
    frozenAmount: 2000000,
    paidAmount: 4000000,
    maxPayRatio: 85,
    signDate: '2026-01-10',
    startDate: '2026-01-15',
    endDate: '2026-12-31',
    status: 'ACTIVE',
    createdBy: '林青',
    createdAt: '2026-01-10 09:00:00'
  },
  {
    id: 2,
    contractNo: 'HT-2026-002',
    contractName: '博学楼多媒体与配电设备采购合同',
    projectId: 1,
    counterpartyId: 2,
    originalAmount: 5000000,
    changeAmount: 0,
    currentAmount: 5000000,
    frozenAmount: 0,
    paidAmount: 1000000,
    maxPayRatio: 90,
    signDate: '2026-01-12',
    startDate: '2026-01-16',
    endDate: '2026-10-31',
    status: 'ACTIVE',
    createdBy: '林青',
    createdAt: '2026-01-12 09:00:00'
  },
  {
    id: 3,
    contractNo: 'HT-2026-003',
    contractName: '学生公寓配电增容工程监理合同',
    projectId: 2,
    counterpartyId: 3,
    originalAmount: 3000000,
    changeAmount: 0,
    currentAmount: 3000000,
    frozenAmount: 0,
    paidAmount: 0,
    maxPayRatio: 100,
    signDate: null,
    startDate: '2026-05-01',
    endDate: '2027-04-30',
    status: 'DRAFT',
    createdBy: '许宁',
    createdAt: '2026-04-01 10:00:00'
  }
];

export const DEMO_CHANGES: DemoContractChange[] = [
  {
    id: 1,
    changeNo: 'BG-2026-001',
    contractId: 1,
    contractNo: 'HT-2026-001',
    contractName: '博学楼智慧教室及管网改造施工合同',
    changeType: 'VISA',
    changeAmount: 1500000,
    beforeAmount: 10000000,
    afterAmount: 11500000,
    reason: '博学楼北侧地下给排水管网老化，现场复测增设管廊与检查井',
    status: 'APPROVED',
    applicant: '林青',
    approver: '周明',
    approvedAt: '2026-02-05 10:00:00',
    createdAt: '2026-02-03 09:00:00'
  }
];

export const DEMO_PAYMENTS: DemoPaymentApply[] = [
  {
    id: 1,
    paymentNo: 'FK-2026-001',
    idempotencyKey: 'road-progress-01',
    contractId: 1,
    contractNo: 'HT-2026-001',
    contractName: '博学楼智慧教室及管网改造施工合同',
    projectId: 1,
    projectName: '博学楼智慧教室与管网设施升级工程',
    counterpartyName: '武汉光谷建工集团有限公司',
    payStage: 'PROGRESS',
    applyAmount: 4000000,
    invoiceNo: 'FP-2026-001',
    title: '博学楼智慧教室首期施工进度款',
    status: 'PAID',
    applicant: '林青',
    approver: '周明',
    approveRemark: '首期计量已核定',
    approvedAt: '2026-03-06 10:00:00',
    paidAt: '2026-03-07 11:00:00',
    voucherNo: 'PZ-202603-001',
    applyDate: '2026-03-05'
  },
  {
    id: 2,
    paymentNo: 'FK-2026-002',
    idempotencyKey: 'road-drain-01',
    contractId: 1,
    contractNo: 'HT-2026-001',
    contractName: '博学楼智慧教室及管网改造施工合同',
    projectId: 1,
    projectName: '博学楼智慧教室与管网设施升级工程',
    counterpartyName: '武汉光谷建工集团有限公司',
    payStage: 'PROGRESS',
    applyAmount: 1000000,
    invoiceNo: null,
    title: '管廊分项计量款（缺少监理签章退回）',
    status: 'REJECTED',
    applicant: '林青',
    approver: '周明',
    approveRemark: '缺少监理签章',
    approvedAt: '2026-03-21 10:00:00',
    paidAt: null,
    voucherNo: null,
    applyDate: '2026-03-20'
  },
  {
    id: 3,
    paymentNo: 'FK-2026-003',
    idempotencyKey: 'steel-batch-01',
    contractId: 2,
    contractNo: 'HT-2026-002',
    contractName: '博学楼多媒体与配电设备采购合同',
    projectId: 1,
    projectName: '博学楼智慧教室与管网设施升级工程',
    counterpartyName: '湖北华电智慧电气有限公司',
    payStage: 'PROGRESS',
    applyAmount: 1000000,
    invoiceNo: 'FP-2026-002',
    title: '首批多媒体及配电柜到货验收款',
    status: 'PAID',
    applicant: '林青',
    approver: '周明',
    approveRemark: '验收单与发票相符',
    approvedAt: '2026-04-07 10:00:00',
    paidAt: '2026-04-08 11:00:00',
    voucherNo: 'PZ-202604-001',
    applyDate: '2026-04-06'
  },
  {
    id: 4,
    paymentNo: 'FK-2026-004',
    idempotencyKey: 'road-progress-02',
    contractId: 1,
    contractNo: 'HT-2026-001',
    contractName: '博学楼智慧教室及管网改造施工合同',
    projectId: 1,
    projectName: '博学楼智慧教室与管网设施升级工程',
    counterpartyName: '武汉光谷建工集团有限公司',
    payStage: 'PROGRESS',
    applyAmount: 2000000,
    invoiceNo: 'FP-2026-003',
    title: '博学楼二期进度款，含已补齐签章的管廊改造',
    status: 'PENDING',
    applicant: '林青',
    approver: null,
    approveRemark: null,
    approvedAt: null,
    paidAt: null,
    voucherNo: null,
    applyDate: '2026-04-10'
  }
];

export const DEMO_LEDGERS: DemoFundLedger[] = [
  {
    id: 1,
    ledgerNo: 'LS-2026-001',
    projectId: 1,
    contractId: 1,
    contractNo: 'HT-2026-001',
    bizType: 'CONTRACT_SIGN',
    bizNo: 'HT-2026-001',
    deltaAmount: 10000000,
    beforeFrozen: 0,
    afterFrozen: 0,
    beforePaid: 0,
    afterPaid: 0,
    beforeAvailable: 0,
    afterAvailable: 10000000,
    operator: '林青',
    remark: '施工合同签约',
    createdAt: '2026-01-10 09:00:00'
  },
  {
    id: 2,
    ledgerNo: 'LS-2026-002',
    projectId: 1,
    contractId: 2,
    contractNo: 'HT-2026-002',
    bizType: 'CONTRACT_SIGN',
    bizNo: 'HT-2026-002',
    deltaAmount: 5000000,
    beforeFrozen: 0,
    afterFrozen: 0,
    beforePaid: 0,
    afterPaid: 0,
    beforeAvailable: 0,
    afterAvailable: 5000000,
    operator: '林青',
    remark: '钢材采购合同签约',
    createdAt: '2026-01-12 09:00:00'
  },
  {
    id: 3,
    ledgerNo: 'LS-2026-003',
    projectId: 1,
    contractId: 1,
    contractNo: 'HT-2026-001',
    bizType: 'CHANGE_APPROVE',
    bizNo: 'BG-2026-001',
    deltaAmount: 1500000,
    beforeFrozen: 0,
    afterFrozen: 0,
    beforePaid: 0,
    afterPaid: 0,
    beforeAvailable: 10000000,
    afterAvailable: 11500000,
    operator: '周明',
    remark: '箱涵签证生效',
    createdAt: '2026-02-05 10:00:00'
  },
  {
    id: 4,
    ledgerNo: 'LS-2026-004',
    projectId: 1,
    contractId: 1,
    contractNo: 'HT-2026-001',
    bizType: 'PAY_FREEZE',
    bizNo: 'FK-2026-001',
    deltaAmount: 4000000,
    beforeFrozen: 0,
    afterFrozen: 4000000,
    beforePaid: 0,
    afterPaid: 0,
    beforeAvailable: 11500000,
    afterAvailable: 7500000,
    operator: '林青',
    remark: '首期申请占用余额',
    createdAt: '2026-03-05 09:00:00'
  },
  {
    id: 5,
    ledgerNo: 'LS-2026-005',
    projectId: 1,
    contractId: 1,
    contractNo: 'HT-2026-001',
    bizType: 'PAY_APPROVE',
    bizNo: 'FK-2026-001',
    deltaAmount: 0,
    beforeFrozen: 4000000,
    afterFrozen: 4000000,
    beforePaid: 0,
    afterPaid: 0,
    beforeAvailable: 7500000,
    afterAvailable: 7500000,
    operator: '周明',
    remark: '审批通过，继续冻结',
    createdAt: '2026-03-06 10:00:00'
  },
  {
    id: 6,
    ledgerNo: 'LS-2026-006',
    projectId: 1,
    contractId: 1,
    contractNo: 'HT-2026-001',
    bizType: 'PAY_SETTLE',
    bizNo: 'FK-2026-001',
    deltaAmount: 4000000,
    beforeFrozen: 4000000,
    afterFrozen: 0,
    beforePaid: 0,
    afterPaid: 4000000,
    beforeAvailable: 7500000,
    afterAvailable: 7500000,
    operator: '唐静',
    remark: '首期冻结转实付',
    createdAt: '2026-03-07 11:00:00'
  },
  {
    id: 7,
    ledgerNo: 'LS-2026-007',
    projectId: 1,
    contractId: 1,
    contractNo: 'HT-2026-001',
    bizType: 'PAY_FREEZE',
    bizNo: 'FK-2026-002',
    deltaAmount: 1000000,
    beforeFrozen: 0,
    afterFrozen: 1000000,
    beforePaid: 4000000,
    afterPaid: 4000000,
    beforeAvailable: 7500000,
    afterAvailable: 6500000,
    operator: '林青',
    remark: '箱涵计量申请冻结',
    createdAt: '2026-03-20 09:00:00'
  },
  {
    id: 8,
    ledgerNo: 'LS-2026-008',
    projectId: 1,
    contractId: 1,
    contractNo: 'HT-2026-001',
    bizType: 'PAY_UNFREEZE',
    bizNo: 'FK-2026-002',
    deltaAmount: 1000000,
    beforeFrozen: 1000000,
    afterFrozen: 0,
    beforePaid: 4000000,
    afterPaid: 4000000,
    beforeAvailable: 6500000,
    afterAvailable: 7500000,
    operator: '周明',
    remark: '驳回后释放余额',
    createdAt: '2026-03-21 10:00:00'
  },
  {
    id: 9,
    ledgerNo: 'LS-2026-009',
    projectId: 1,
    contractId: 2,
    contractNo: 'HT-2026-002',
    bizType: 'PAY_FREEZE',
    bizNo: 'FK-2026-003',
    deltaAmount: 1000000,
    beforeFrozen: 0,
    afterFrozen: 1000000,
    beforePaid: 0,
    afterPaid: 0,
    beforeAvailable: 5000000,
    afterAvailable: 4000000,
    operator: '林青',
    remark: '首批钢材申请冻结',
    createdAt: '2026-04-06 09:00:00'
  },
  {
    id: 10,
    ledgerNo: 'LS-2026-010',
    projectId: 1,
    contractId: 2,
    contractNo: 'HT-2026-002',
    bizType: 'PAY_APPROVE',
    bizNo: 'FK-2026-003',
    deltaAmount: 0,
    beforeFrozen: 1000000,
    afterFrozen: 1000000,
    beforePaid: 0,
    afterPaid: 0,
    beforeAvailable: 4000000,
    afterAvailable: 4000000,
    operator: '周明',
    remark: '审批通过，继续冻结',
    createdAt: '2026-04-07 10:00:00'
  },
  {
    id: 11,
    ledgerNo: 'LS-2026-011',
    projectId: 1,
    contractId: 2,
    contractNo: 'HT-2026-002',
    bizType: 'PAY_SETTLE',
    bizNo: 'FK-2026-003',
    deltaAmount: 1000000,
    beforeFrozen: 1000000,
    afterFrozen: 0,
    beforePaid: 0,
    afterPaid: 1000000,
    beforeAvailable: 4000000,
    afterAvailable: 4000000,
    operator: '唐静',
    remark: '到货款冻结转实付',
    createdAt: '2026-04-08 11:00:00'
  },
  {
    id: 12,
    ledgerNo: 'LS-2026-012',
    projectId: 1,
    contractId: 1,
    contractNo: 'HT-2026-001',
    bizType: 'PAY_FREEZE',
    bizNo: 'FK-2026-004',
    deltaAmount: 2000000,
    beforeFrozen: 0,
    afterFrozen: 2000000,
    beforePaid: 4000000,
    afterPaid: 4000000,
    beforeAvailable: 7500000,
    afterAvailable: 5500000,
    operator: '林青',
    remark: '第二期申请占用余额',
    createdAt: '2026-04-10 09:00:00'
  }
];

export const DEMO_APPROVALS: DemoApprovalRecord[] = [
  {
    id: 1,
    bizType: 'CONTRACT_CHANGE',
    bizId: 1,
    bizNo: 'BG-2026-001',
    action: 'SUBMIT',
    fromStatus: 'DRAFT',
    toStatus: 'PENDING',
    operator: '林青',
    comment: '提交现场签证',
    createdAt: '2026-02-03 09:00:00'
  },
  {
    id: 2,
    bizType: 'CONTRACT_CHANGE',
    bizId: 1,
    bizNo: 'BG-2026-001',
    action: 'APPROVE',
    fromStatus: 'PENDING',
    toStatus: 'APPROVED',
    operator: '周明',
    comment: '同意增补 150 万元',
    createdAt: '2026-02-05 10:00:00'
  },
  {
    id: 3,
    bizType: 'PAYMENT_APPLY',
    bizId: 1,
    bizNo: 'FK-2026-001',
    action: 'PAY',
    fromStatus: 'APPROVED',
    toStatus: 'PAID',
    operator: '唐静',
    comment: '凭证 PZ-202603-001',
    createdAt: '2026-03-07 11:00:00'
  },
  {
    id: 4,
    bizType: 'PAYMENT_APPLY',
    bizId: 2,
    bizNo: 'FK-2026-002',
    action: 'REJECT',
    fromStatus: 'PENDING',
    toStatus: 'REJECTED',
    operator: '周明',
    comment: '缺少监理签章',
    createdAt: '2026-03-21 10:00:00'
  },
  {
    id: 5,
    bizType: 'PAYMENT_APPLY',
    bizId: 3,
    bizNo: 'FK-2026-003',
    action: 'PAY',
    fromStatus: 'APPROVED',
    toStatus: 'PAID',
    operator: '唐静',
    comment: '凭证 PZ-202604-001',
    createdAt: '2026-04-08 11:00:00'
  },
  {
    id: 6,
    bizType: 'PAYMENT_APPLY',
    bizId: 4,
    bizNo: 'FK-2026-004',
    action: 'SUBMIT',
    fromStatus: 'DRAFT',
    toStatus: 'PENDING',
    operator: '林青',
    comment: '提交第二期计量',
    createdAt: '2026-04-10 09:00:00'
  }
];

export const DEMO_NOTICES = [
  {
    id: 'N1',
    title: '学校召开2026年校园设施升级改造推进会（博学楼/文盛苑/文博楼专题）',
    topFlag: true,
    date: '12-23',
    content: '分管校领导召集后勤保卫处、实验室及设备管理处、财务处、教务处与信息化管理中心，专题推进博学楼报告厅、笃志楼/本立楼/道生楼智慧教室、文盛苑学生公寓2/5/6/9/10栋配电与热水焕新及文博楼（图书馆）消防暖通升级。'
  },
  {
    id: 'N2',
    title: '关于严格执行全校设施修缮强制会签与分类销项制度的通知',
    topFlag: true,
    date: '12-21',
    content: '全校合同签约、变更签证（按 10 万 / 50 万分级）、资金支付与工程结算一律强制走多部门会签；正式立项工程须经三方竣工联合验收合格（PASS）方可销项，保修返修与零星维修须录入完工复验确认说明。'
  },
  {
    id: 'N3',
    title: '文新园食堂（勤仁坡东侧）三层油烟净化与燃气联锁改造进入动火审批',
    topFlag: false,
    date: '12-19',
    content: '后勤保卫处联合安全员已核验文新园食堂施工入校人员特种作业证与消防旁站方案，提醒各参建单位电焊动火与临水临电接驳须提前在「施工过程管理」申领作业许可。'
  },
  {
    id: 'N4',
    title: '工程实训楼机电与信息学部实验室通风柜改造完成现场变更测算',
    topFlag: false,
    date: '12-16',
    content: '机械与电气工程学部、信息科学与技术学部联报的实训楼通风及配电增容现场签证已由审计法务处完成投控测算，请相关处室在「待办中心」及时完成并行会签。'
  },
  {
    id: 'N5',
    title: '第十三届红枫文化节及第二十一届运动会期间校园文明施工管控通知',
    topFlag: false,
    date: '12-12',
    content: '红枫大道、南山红枫林周边及风雨操场、田径运动场片区在大型校园活动期间实行错峰施工与物料围挡管理，入校施工车辆统一按报备车牌通行。'
  },
  {
    id: 'N6',
    title: '文博楼（图书馆）消防暖通改造与文景园食堂地面防滑翻新进入结算审定',
    topFlag: false,
    date: '12-08',
    content: '上述两项工程已完成三方竣工联合验收（结论合格），工程结算单已送审并推送审计处，质保金按审定造价 3% 预留，满一年质保期复验无缺陷后方可申领返还。'
  }
];
