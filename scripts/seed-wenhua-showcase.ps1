param(
  [string]$MysqlHost = '127.0.0.1',
  [int]$MysqlPort = 3306,
  [string]$MysqlUser = 'root',
  [string]$MysqlPassword = $env:SPRING_DATASOURCE_PASSWORD,
  [string]$Database = 'contract_fund_guard',
  [string]$MysqlExe = 'D:\MySQL\MySQL Server 8.4\bin\mysql.exe',
  [string]$JavaExe = 'C:\Program Files\Eclipse Adoptium\jdk-21.0.11.10-hotspot\bin\java.exe',
  [string]$JarPath = 'D:\Desktop\咸宁\contract-fund-guard\target\contract-fund-guard-0.0.1-SNAPSHOT.jar',
  [int]$TempPort = 18092
)

$ErrorActionPreference = 'Stop'

if (-not $MysqlPassword) {
  $MysqlPassword = $env:MYSQL_PWD
}
if (-not $MysqlPassword) {
  throw '请通过 -MysqlPassword 或环境变量 SPRING_DATASOURCE_PASSWORD / MYSQL_PWD 提供本机 MySQL 密码。'
}
if (-not (Test-Path $JarPath)) {
  throw "未找到可执行 JAR：$JarPath，请先运行 mvn -B package -DskipTests。"
}

Write-Host "=== 1. 重建空库 $Database（utf8mb4） ==="
$env:MYSQL_PWD = $MysqlPassword
& $MysqlExe -h $MysqlHost -P $MysqlPort -u $MysqlUser -e "DROP DATABASE IF EXISTS ``$Database``; CREATE DATABASE ``$Database`` DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;"
if ($LASTEXITCODE -ne 0) { throw '重建 MySQL 数据库失败' }

$jdbcUrl = "jdbc:mysql://${MysqlHost}:${MysqlPort}/${Database}?characterEncoding=UTF-8&connectionTimeZone=Asia/Shanghai&sslMode=PREFERRED&allowPublicKeyRetrieval=true"
$env:SPRING_DATASOURCE_URL = $jdbcUrl
$env:SPRING_DATASOURCE_USERNAME = $MysqlUser
$env:SPRING_DATASOURCE_PASSWORD = $MysqlPassword

$outLog = Join-Path $env:TEMP 'whc-seed-server.out.log'
$errLog = Join-Path $env:TEMP 'whc-seed-server.err.log'
$proc = Start-Process -FilePath $JavaExe -ArgumentList @(
  '-jar', $JarPath,
  "--server.port=$TempPort",
  '--spring.profiles.active=local',
  '--fundguard.auth.enforce=true',
  '--fundguard.workflow.enforce=true'
) -PassThru -WindowStyle Hidden -RedirectStandardOutput $outLog -RedirectStandardError $errLog

$base = "http://127.0.0.1:$TempPort"

function Api([string]$Role, [string]$Method, [string]$Path, $Body = $null) {
  $headers = @{}
  if ($Role -and $script:Tokens.ContainsKey($Role)) {
    $headers['Authorization'] = "Bearer $($script:Tokens[$Role])"
  }
  $params = @{ Method = $Method; Uri = "$base$Path"; Headers = $headers; ContentType = 'application/json; charset=utf-8' }
  if ($null -ne $Body) {
    $json = ($Body | ConvertTo-Json -Depth 12 -Compress)
    $params['Body'] = [System.Text.Encoding]::UTF8.GetBytes($json)
  }
  try {
    $res = Invoke-RestMethod @params
  } catch {
    $bodyText = ''
    if ($_.Exception.Response) {
      $s = $_.Exception.Response.GetResponseStream()
      $r = New-Object System.IO.StreamReader($s, [System.Text.Encoding]::UTF8)
      $bodyText = $r.ReadToEnd()
    }
    throw "HTTP ERROR [$Role] $Method $Path => $($_.Exception.Message) | $bodyText"
  }
  if (-not $res.success) {
    throw "API ERROR [$Role] $Method $Path => $($res | ConvertTo-Json -Compress)"
  }
  return $res.data
}

function Get-PendingTask([long]$WfId, [string]$Role) {
  $detail = Api $Role 'GET' "/api/v1/workflows/instances/$WfId"
  $roleUpper = $Role.ToUpperInvariant()
  $task = @($detail.tasks | Where-Object { $_.assigneeRole -eq $roleUpper -and $_.status -eq 'PENDING' }) | Select-Object -First 1
  if (-not $task) { throw "未找到流程 #$WfId 角色 $roleUpper 的待办任务" }
  return $task
}

function Sign-Task([long]$WfId, [string]$Role, [string]$Comment = '同意', $FieldValues = $null, $CcRoles = $null) {
  $task = Get-PendingTask $WfId $Role
  $body = @{ comment = $Comment }
  if ($FieldValues) { $body['fieldValues'] = $FieldValues }
  if ($CcRoles) { $body['ccRoles'] = $CcRoles }
  return Api $Role 'POST' "/api/v1/workflows/tasks/$($task.id)/approve" $body
}

function Sign-ContractFull([long]$ContractId, [decimal]$Amount, [string]$Label) {
  $res = Api 'operator' 'POST' "/api/v1/contracts/$ContractId/start-sign" @{
    comment = "发起《$Label》多部门并行会签"; ccRoles = @('LEADER')
  }
  $wfId = [long]$res.wfInstanceId
  Sign-Task $wfId 'admin' '后勤保卫处复核技术条款与工程范围无误，同意签约' | Out-Null
  Sign-Task $wfId 'audit' '审计法务处复核合同价款、履约及质保条款合规，同意签约' | Out-Null
  Sign-Task $wfId 'finance' '财务处核对经费指标与支付比例符合规定，同意签约' | Out-Null
  if ($Amount -ge 500000) {
    Sign-Task $wfId 'leader' '分管校领导审批同意正式签约实施' | Out-Null
  }
  return $wfId
}

function Sign-ChangeFull([long]$WfId, [decimal]$AbsAmount, [string]$AuditComment = '投控核价无误', $AssessedAmount = $null) {
  $fv = @{ needAuditConfirm = 1 }
  if ($null -ne $AssessedAmount) { $fv['assessedAmount'] = $AssessedAmount }
  Sign-Task $WfId 'audit' $AuditComment $fv | Out-Null
  $eff = if ($null -ne $AssessedAmount) { [decimal]$AssessedAmount } else { $AbsAmount }
  if ($eff -lt 100000) {
    Sign-Task $WfId 'admin' '低于10万元档，基建与后勤处核准生效' | Out-Null
  } else {
    Sign-Task $WfId 'admin' '基建与后勤处同意变更签证' | Out-Null
    Sign-Task $WfId 'finance' '财务处复核预算余额充足，同意变更' | Out-Null
    if ($eff -ge 500000) {
      Sign-Task $WfId 'leader' '分管校领导终审批准大额变更' | Out-Null
    }
  }
}

function Sign-PaymentFull([long]$WfId, [decimal]$EffectiveAmount, $ApprovedAmount = $null, [string]$DeductReason = $null, [string]$FundSource = $null) {
  $fv = @{}
  if ($null -ne $ApprovedAmount) {
    $fv['approvedAmount'] = $ApprovedAmount
    if ($DeductReason) { $fv['deductReason'] = $DeductReason }
  }
  if ($fv.Count -gt 0) {
    Sign-Task $WfId 'audit' "投控复核计量并核定金额为 $ApprovedAmount 元" $fv | Out-Null
  } else {
    Sign-Task $WfId 'audit' '投控复核工程量与发票一致，同意按申报额支付' | Out-Null
  }
  $f2 = if ($FundSource) { @{ fundSource = $FundSource } } else { $null }
  Sign-Task $WfId 'admin' '基建与后勤处核验进度达标，同意支付' | Out-Null
  Sign-Task $WfId 'finance' '计划财务处复核资金额度合规，同意拨付' $f2 | Out-Null
  if ($EffectiveAmount -ge 500000) {
    Sign-Task $WfId 'leader' '分管校领导审批同意资金支付' | Out-Null
  }
}

function Sign-AcceptanceFull([long]$WfId, [string]$Conclusion, [string]$Rect = $null) {
  $fv = @{ conclusion = $Conclusion }
  if ($Rect) { $fv['rectifications'] = $Rect }
  $msg = if ($Conclusion -eq 'PASS') { '三方现场联合验收合格，签字确认' } else { "验收发现整改项：$Rect" }
  Sign-Task $WfId 'admin' $msg $fv | Out-Null
  Sign-Task $WfId 'audit' $msg | Out-Null
  Sign-Task $WfId 'finance' $msg | Out-Null
}

function Sign-SettlementFull([long]$WfId, [decimal]$Prelim, [decimal]$Approved, [decimal]$Rate, [string]$DueDate, [string]$Feedback) {
  Sign-Task $WfId 'audit' "初审造价 $Prelim 元：$Feedback" @{ prelimAmount = $Prelim; auditFeedback = $Feedback } | Out-Null
  Sign-Task $WfId 'admin' "同意按 $Approved 元审定，预留 ${Rate}% 质保金" @{ approvedAmount = $Approved; retentionRate = $Rate; retentionDueDate = $DueDate } | Out-Null
  Sign-Task $WfId 'finance' '财务处复核结算台账与质保金口径一致' | Out-Null
  if ($Approved -ge 500000) {
    Sign-Task $WfId 'leader' '分管校领导终审批准工程结算审定' | Out-Null
  }
}

try {
  Write-Host '=== 2. 启动后端自动执行 Flyway V1~V7 迁移 ==='
  $ready = $false
  for ($i = 0; $i -lt 50; $i++) {
    Start-Sleep -Milliseconds 500
    try {
      $h = Invoke-RestMethod "$base/api/v1/health" -TimeoutSec 2
      if ($h.success) { $ready = $true; break }
    } catch {}
    if ($proc.HasExited) { break }
  }
  if (-not $ready) {
    if (Test-Path $outLog) { Get-Content $outLog -Tail 40 }
    if (Test-Path $errLog) { Get-Content $errLog -Tail 40 }
    throw '后端未能在 25s 内启动就绪'
  }

  $script:Tokens = @{}
  foreach ($u in @('admin', 'operator', 'audit', 'finance', 'leader')) {
    $login = Api '' 'POST' '/api/v1/auth/login' @{ username = $u; password = 'password123' }
    $script:Tokens[$u] = $login.token
  }
  Write-Host '  -> 5 个文华学院岗位 JWT 登录完成'

  # =========================================================================
  # 3. 新增 8 家武汉本地高校建设合作单位（共 12 家）
  # =========================================================================
  Write-Host '=== 3. 写入参建单位（共 12 家） ==='
  $partySpecs = @(
    @{ creditCode='91420100MA00000005'; companyName='武汉东湖机电安装工程有限公司'; partyType='CONTRACTOR'; bankName='中国建设银行武汉关山支行'; bankAccount='42050186500800000105'; contactName='周工'; contactPhone='027-87590005' },
    @{ creditCode='91420100MA00000006'; companyName='湖北光谷智能教学装备有限公司'; partyType='SUPPLIER'; bankName='中国工商银行武汉光谷支行'; bankAccount='32020067192000000106'; contactName='胡工'; contactPhone='027-87590006' },
    @{ creditCode='91420100MA00000007'; companyName='武汉江城消防安全工程有限公司'; partyType='CONTRACTOR'; bankName='招商银行武汉光谷科技支行'; bankAccount='12790512881000000107'; contactName='郑工'; contactPhone='027-87590007' },
    @{ creditCode='91420100MA00000008'; companyName='湖北楚风建筑装饰工程有限公司'; partyType='CONTRACTOR'; bankName='中国农业银行武汉东湖支行'; bankAccount='17034101040000000108'; contactName='孙工'; contactPhone='027-87590008' },
    @{ creditCode='91420100MA00000009'; companyName='武汉绿茵体育设施工程有限公司'; partyType='CONTRACTOR'; bankName='交通银行武汉光谷支行'; bankAccount='42186100101800000109'; contactName='马工'; contactPhone='027-87590009' },
    @{ creditCode='91420100MA00000010'; companyName='湖北华信工程造价咨询监理有限公司'; partyType='SUPERVISOR'; bankName='汉口银行光谷分行'; bankAccount='00501100015800000110'; contactName='钱工'; contactPhone='027-87590010' },
    @{ creditCode='91420100MA00000011'; companyName='武汉智汇厨房环保设备有限公司'; partyType='SUPPLIER'; bankName='中国银行武汉光谷支行'; bankAccount='56125752180000000111'; contactName='罗工'; contactPhone='027-87590011' },
    @{ creditCode='91420100MA00000012'; companyName='湖北省城建设计研究总院有限公司'; partyType='DESIGN'; bankName='中信银行武汉东湖支行'; bankAccount='81115010128000000112'; contactName='许工'; contactPhone='027-87590012' }
  )
  $parties = @{}
  $idx = 5
  foreach ($ps in $partySpecs) {
    $p = Api 'operator' 'POST' '/api/v1/counterparties' $ps
    $parties[$idx] = [long]$p.id
    $idx++
  }

  # =========================================================================
  # 4. 修缮申报与分流立项（共 17 条报修 -> 12 个文华学院真实项目）
  # =========================================================================
  Write-Host '=== 4. 写入文华学院真实校园修缮申报与立项（17 条报修 / 12 个项目） ==='
  # 既有 BX-2026-003（博学楼208教室投影幕布电机异响）走保修返修并完成复验销项
  Api 'admin' 'POST' '/api/v1/repairs/3/triage' @{
    routeType = 'WARRANTY'; linkedContractId = 1
    triageRemark = '核查尚在博学楼智慧教室施工合同质保期内，已通知武汉光谷建工免费保修更换电机'
  } | Out-Null
  Api 'admin' 'POST' '/api/v1/repairs/3/close' @{
    closeRemark = '施工单位已更换静音幕布电机并完成升降调试，信息科学与技术学部实验室管理员签字复验合格'
  } | Out-Null

  $formalSpecs = @(
    @{ key='p4'; title='笃志楼智慧教室多媒体与空调联控改造'; building='笃志楼'; loc='2-4层公共及经管专用教室'; dept='经济管理学部'; reporter='张老师'; phone='027-87592104'; est=2400000; desc='笃志楼20间教室投影设备老化、夏季空调能耗高，申报统一升级智慧黑板与集中空调联控'; pName='笃志楼经济管理学部智慧教室与多媒体升级工程'; budget=2400000; fCode='WH-JF-2026-04'; fName='本科教学设施提质专项'; fSrc='FISCAL'; mgr='周明' },
    @{ key='p5'; title='本立楼同声传译与语音实训室声学改造'; building='本立楼'; loc='3-5层语言实验中心'; dept='国际交流与语言智能学院'; reporter='刘老师'; phone='027-87592105'; est=1800000; desc='本立楼原有语音室吸音板脱落、耳机终端接口故障，需升级数智化语音实训环境'; pName='本立楼国际交流与语言智能学院语音实训室改造'; budget=1800000; fCode='WH-JF-2026-05'; fName='外语与语言智能实践平台专项'; fSrc='FISCAL'; mgr='许宁' },
    @{ key='p6'; title='道生楼建筑模型室与创意工坊照明改造'; building='道生楼'; loc='1-2层设计工坊与展厅'; dept='数智城建与创意设计学部'; reporter='陈老师'; phone='027-87592106'; est=1500000; desc='设计工坊显色照明不足、模型切割区排尘管道老化，影响毕业设计制作与安全'; pName='道生楼数智城建与创意设计学部建筑模型室改造'; budget=1500000; fCode='WH-JF-2026-06'; fName='城建创意实验空间改善自筹'; fSrc='SELF_FUNDED'; mgr='周明' },
    @{ key='p7'; title='工程实训楼机电与信息实验室通风柜强电增容'; building='工程实训楼'; loc='A栋1-3层机电及电子实训室'; dept='机械与电气工程学部'; reporter='吴老师'; phone='027-87592107'; est=3200000; desc='新增智能制造及嵌入式实训台后原有配电负荷告急，排风柜风压不足需整栋增容改造'; pName='工程实训楼机械与电气学部通风柜及强电增容'; budget=3200000; fCode='WH-JF-2026-07'; fName='实验室及设备安全改造专项'; fSrc='FISCAL'; mgr='周明' },
    @{ key='p8'; title='文盛苑学生公寓2/5/6/9/10栋热水与卫浴焕新'; building='文盛苑学生公寓'; loc='2/5/6/9/10栋公共走廊及洗漱间'; dept='党委学生工作部（处）'; reporter='王老师'; phone='027-87592108'; est=4600000; desc='多栋学生公寓热水循环管锈蚀、卫生间防水老化渗水，纳入暑期宿舍焕新重点工程'; pName='文盛苑学生公寓2/5/6/9/10栋热水与卫浴焕新工程'; budget=4600000; fCode='WH-JF-2026-08'; fName='学生公寓条件改善自筹专项'; fSrc='SELF_FUNDED'; mgr='许宁' },
    @{ key='p9'; title='文景园食堂三层油烟净化与后厨防滑地面翻新'; building='文景园食堂'; loc='1-3层后厨及操作间'; dept='后勤保卫处'; reporter='赵主管'; phone='027-87592109'; est=1350000; desc='文景园食堂三层油烟净化效率下降、洗消间地砖打滑积水，需升级环保净化与防滑地坪'; pName='文景园食堂三层油烟净化与后厨防滑地面翻新'; budget=1350000; fCode='WH-JF-2026-09'; fName='校园餐饮环境提档自筹经费'; fSrc='SELF_FUNDED'; mgr='周明' },
    @{ key='p10'; title='文新园食堂（勤仁坡东侧）燃气联锁与冷库配电改造'; building='文新园食堂'; loc='勤仁坡东侧1-3层厨房与冷库'; dept='后勤保卫处'; reporter='李主管'; phone='027-87592110'; est=1600000; desc='按消防安全排查要求加装燃气泄漏自动切断联锁装置，并改造冷库独立双回路供电'; pName='文新园食堂燃气安全联锁与冷库配电改造工程'; budget=1600000; fCode='WH-JF-2026-10'; fName='食品安全与消防隐患整改专项'; fSrc='SELF_FUNDED'; mgr='周明' },
    @{ key='p11'; title='风雨操场与田径运动场看台防渗及跑道面层翻新'; building='风雨操场'; loc='主席台看台及标准400米跑道'; dept='基础科学学部'; reporter='孙老师'; phone='027-87592111'; est=2800000; desc='运动会前排查发现看台伸缩缝渗水、弯道塑胶局部脱粒，申请暑期集中防渗翻新'; pName='风雨操场与田径运动场看台防渗及跑道翻新工程'; budget=2800000; fCode='WH-JF-2026-11'; fName='体育教学场馆维护专项经费'; fSrc='FISCAL'; mgr='许宁' },
    @{ key='p12'; title='大学生活动中心与行政楼消防联动及无障碍升级'; building='大学生活动中心'; loc='礼堂及行政楼A/B座出入口'; dept='信息化管理中心'; reporter='黄老师'; phone='027-87592112'; est=2100000; desc='大活礼堂消防广播与排烟阀联动老化，同步完善行政楼与礼堂无障碍通道与智慧门禁'; pName='大学生活动中心与行政楼消防联动及无障碍升级'; budget=2100000; fCode='WH-JF-2026-12'; fName='平安校园与公共服务提升专项'; fSrc='FISCAL'; mgr='周明' }
  )

  $repairs = @{}
  $projects = @{ p1 = 1L; p2 = 2L; p3 = 3L }
  foreach ($s in $formalSpecs) {
    $r = Api 'operator' 'POST' '/api/v1/repairs' @{
      title = $s.title; buildingName = $s.building; locationDetail = $s.loc
      reporterDept = $s.dept; reporterName = $s.reporter; reporterPhone = $s.phone
      estimatedAmount = $s.est; description = $s.desc
    }
    $tr = Api 'admin' 'POST' "/api/v1/repairs/$($r.id)/triage" @{
      routeType = 'FORMAL_PROJECT'; triageRemark = "现场踏勘属实，纳入2026年度校园设施升级正式立项（$($s.fCode)）"
      projectName = $s.pName; budgetAmount = $s.budget; fundCode = $s.fCode
      fundName = $s.fName; fundSource = $s.fSrc; managerName = $s.mgr
    }
    $repairs[$s.key] = [long]$r.id
    $projects[$s.key] = [long]$tr.linkedProjectId
  }

  # 额外 5 条校园日常修缮（保修实施中、零星已销项、零星实施中、2 条待分流）
  $rWar = Api 'operator' 'POST' '/api/v1/repairs' @{
    title = '教学楼一区302智慧黑板功放模块异响'; buildingName = '教学楼一区'; locationDetail = '302多媒体教室讲台'
    reporterDept = '教务处'; reporterName = '杨老师'; reporterPhone = '027-87592113'
    estimatedAmount = 4800; description = '上课时音响间歇啸叫，设备仍在原采购合同质保期内'
  }
  Api 'admin' 'POST' "/api/v1/repairs/$($rWar.id)/triage" @{
    routeType = 'WARRANTY'; linkedContractId = 2; triageRemark = '已派单湖北华电智慧电气售后团队于本周五前上门免费更换功放模块'
  } | Out-Null

  $rMin1 = Api 'operator' 'POST' '/api/v1/repairs' @{
    title = '行政楼B座东侧走廊红外感应照明批量更换'; buildingName = '行政楼'; locationDetail = 'B座2-4层东侧走道'
    reporterDept = '学校办公室'; reporterName = '胡老师'; reporterPhone = '027-87592114'
    estimatedAmount = 6200; description = '18盏走廊声光控吸顶灯失灵常亮，存在安全与能耗浪费'
  }
  Api 'admin' 'POST' "/api/v1/repairs/$($rMin1.id)/triage" @{
    routeType = 'MINOR_REPAIR'; triageRemark = '金额不足1万元，转后勤保卫处水电维修班组零星更换'
  } | Out-Null
  Api 'admin' 'POST' "/api/v1/repairs/$($rMin1.id)/close" @{
    closeRemark = '水电班组已全部更换为LED雷达感应灯具，学校办公室签字确认亮度与延时正常'
  } | Out-Null

  $rMin2 = Api 'operator' 'POST' '/api/v1/repairs' @{
    title = '教学楼二区一层直饮水机滤芯及截止阀维修'; buildingName = '教学楼二区'; locationDetail = '一层北侧茶水间'
    reporterDept = '人文社会科学学部'; reporterName = '彭老师'; reporterPhone = '027-87592115'
    estimatedAmount = 3600; description = '直饮水机进水截止阀渗水、出水流速变慢，申请尽快抢修'
  }
  Api 'admin' 'POST' "/api/v1/repairs/$($rMin2.id)/triage" @{
    routeType = 'MINOR_REPAIR'; triageRemark = '已派后勤维修班组领料抢修，预计2日内完工复验'
  } | Out-Null

  Api 'operator' 'POST' '/api/v1/repairs' @{
    title = '南山红枫林步道夜间太阳能路灯8处故障'; buildingName = '博学楼'; locationDetail = '南山红枫林步道沿线'
    reporterDept = '后勤保卫处'; reporterName = '曹老师'; reporterPhone = '027-87592116'
    estimatedAmount = 28000; description = '红枫文化节前夜间巡查发现8盏庭院路灯不亮、灯杆底座锈蚀，待核实分流方案'
  } | Out-Null

  Api 'operator' 'POST' '/api/v1/repairs' @{
    title = '室内体育馆北门玻璃雨棚密封胶老化渗水'; buildingName = '室内体育馆'; locationDetail = '北入口门厅上方'
    reporterDept = '基础科学学部'; reporterName = '谢老师'; reporterPhone = '027-87592117'
    estimatedAmount = 65000; description = '雨天入口门厅严重滴水影响师生通行安全，需高空吊篮更换结构胶与排水槽'
  } | Out-Null

  # =========================================================================
  # 5. 采购结果登记（共 14 条：原有 3 条 + 新增 11 条）
  # =========================================================================
  Write-Host '=== 5. 写入采购结果登记（共 14 条） ==='
  $procSpecs = @(
    @{ key='pr4';  p='p4';  title='笃志楼智慧教室多媒体与空调联控施工磋商'; method='COMPETITIVE_NEGOTIATION'; winner=$parties[6]; amt=1800000; date='2026-04-12'; doc='WH-CS-2026-004'; remark='竞争性磋商成交，含20间智慧教室集成' },
    @{ key='pr5';  p='p5';  title='本立楼语音实训室声学装修与设备采购招标'; method='OPEN_TENDER'; winner=$parties[8]; amt=1400000; date='2026-04-16'; doc='WH-ZB-2026-005'; remark='公开招标中标，含声学墙板与60座语音终端' },
    @{ key='pr6';  p='p6';  title='道生楼建筑模型室照明与排尘改造磋商'; method='COMPETITIVE_NEGOTIATION'; winner=$parties[8]; amt=1100000; date='2026-04-20'; doc='WH-CS-2026-006'; remark='磋商成交，含专业展厅轨道灯与除尘风管' },
    @{ key='pr7';  p='p7';  title='工程实训楼通风柜及强电增容施工招标'; method='OPEN_TENDER'; winner=$parties[5]; amt=2600000; date='2026-04-25'; doc='WH-ZB-2026-007'; remark='公开招标中标，实验室及设备管理处参与评审' },
    @{ key='pr8';  p='p8';  title='文盛苑学生公寓2/5/6/9/10栋热水卫浴改造招标'; method='OPEN_TENDER'; winner=1L; amt=3800000; date='2026-05-04'; doc='WH-ZB-2026-008'; remark='暑期宿舍焕新总包公开招标中标' },
    @{ key='pr9';  p='p9';  title='文景园食堂油烟净化与防滑地坪改造磋商'; method='COMPETITIVE_NEGOTIATION'; winner=$parties[11]; amt=1100000; date='2026-05-08'; doc='WH-CS-2026-009'; remark='磋商成交，含高效静电油烟净化主机' },
    @{ key='pr10'; p='p10'; title='文新园食堂燃气联锁与冷库双回路配电磋商'; method='COMPETITIVE_NEGOTIATION'; winner=$parties[5]; amt=1200000; date='2026-05-12'; doc='WH-CS-2026-010'; remark='磋商成交，消防及燃气报警联锁改造' },
    @{ key='pr11'; p='p11'; title='风雨操场看台防渗及塑胶跑道翻新招标'; method='OPEN_TENDER'; winner=$parties[9]; amt=2200000; date='2026-05-18'; doc='WH-ZB-2026-011'; remark='公开招标中标，含国标环保透气型跑道面层' },
    @{ key='pr12'; p='p12'; title='大学生活动中心消防联动及无障碍升级磋商'; method='COMPETITIVE_NEGOTIATION'; winner=$parties[7]; amt=1650000; date='2026-05-24'; doc='WH-CS-2026-012'; remark='磋商成交，待合同多部门会签生效' },
    @{ key='pr13'; p='p8';  title='文盛苑公寓焕新工程全过程监理服务框架采购'; method='FRAMEWORK'; winner=$parties[10]; amt=220000; date='2026-05-26'; doc='WH-KJ-2026-013'; remark='框架协议入围单位比选成交，待签合同' },
    @{ key='pr14'; p='p12'; title='大学生活动中心改造施工图深化设计直接委托'; method='DIRECT'; winner=$parties[12]; amt=120000; date='2026-05-28'; doc='WH-ZJ-2026-014'; remark='原建筑设计院深化出图，待签设计合同' }
  )
  $procs = @{ pr3 = 3L }
  foreach ($ps in $procSpecs) {
    $pr = Api 'operator' 'POST' '/api/v1/procurements' @{
      projectId = $projects[$ps.p]; title = $ps.title; procMethod = $ps.method
      winnerCounterpartyId = $ps.winner; dealAmount = $ps.amt; dealDate = $ps.date
      docRef = $ps.doc; remark = $ps.remark
    }
    $procs[$ps.key] = [long]$pr.id
  }

  # =========================================================================
  # 6. 合同起草与多部门会签（共 14 份：原有 3 份 + 新增 11 份）
  # =========================================================================
  Write-Host '=== 6. 写入合同并走真实多部门会签（共 14 份合同） ==='
  $contractSpecs = @(
    @{ key='c4';  p='p3';  party=1L;            proc='pr3';  name='文博楼（图书馆）消防与暖通改造施工合同'; amt=4200000; ratio=85; start='2026-04-15'; end='2026-08-25'; mode='ACTIVE'; push=1 },
    @{ key='c5';  p='p4';  party=$parties[6];   proc='pr4';  name='笃志楼智慧教室多媒体与空调联控合同';   amt=1800000; ratio=85; start='2026-04-20'; end='2026-08-20'; mode='ACTIVE'; push=1 },
    @{ key='c6';  p='p5';  party=$parties[8];   proc='pr5';  name='本立楼语音实训室声学改造施工合同';     amt=1400000; ratio=85; start='2026-04-25'; end='2026-08-25'; mode='ACTIVE'; push=1 },
    @{ key='c7';  p='p6';  party=$parties[8];   proc='pr6';  name='道生楼建筑模型室及创意工坊改造合同';   amt=1100000; ratio=85; start='2026-05-01'; end='2026-08-28'; mode='ACTIVE'; push=0 },
    @{ key='c8';  p='p7';  party=$parties[5];   proc='pr7';  name='工程实训楼通风柜及强电增容施工合同';   amt=2600000; ratio=80; start='2026-05-06'; end='2026-09-15'; mode='ACTIVE'; push=1 },
    @{ key='c9';  p='p8';  party=1L;            proc='pr8';  name='文盛苑学生公寓5栋焕新改造施工总包合同'; amt=3800000; ratio=80; start='2026-05-10'; end='2026-08-30'; mode='ACTIVE'; push=1 },
    @{ key='c10'; p='p9';  party=$parties[11];  proc='pr9';  name='文景园食堂三层油烟净化与地坪翻新合同'; amt=1100000; ratio=85; start='2026-05-15'; end='2026-08-20'; mode='ACTIVE'; push=1 },
    @{ key='c11'; p='p10'; party=$parties[5];   proc='pr10'; name='文新园食堂燃气联锁与冷库配电改造合同'; amt=1200000; ratio=80; start='2026-05-20'; end='2026-09-10'; mode='ACTIVE'; push=0 },
    @{ key='c12'; p='p11'; party=$parties[9];   proc='pr11'; name='风雨操场看台防渗及塑胶跑道翻新合同';   amt=2200000; ratio=85; start='2026-05-25'; end='2026-08-28'; mode='ACTIVE'; push=1 },
    @{ key='c13'; p='p12'; party=$parties[7];   proc='pr12'; name='大学生活动中心消防联动与无障碍施工合同'; amt=1650000; ratio=80; start='2026-06-05'; end='2026-10-30'; mode='SIGNING_COMM'; push=1 }
  )

  $contracts = @{ c1 = 1L; c2 = 2L; c3 = 3L }
  foreach ($cs in $contractSpecs) {
    $c = Api 'operator' 'POST' '/api/v1/contracts' @{
      projectId = $projects[$cs.p]; counterpartyId = $cs.party; procurementId = $procs[$cs.proc]
      contractName = $cs.name; originalAmount = $cs.amt; maxPayRatio = $cs.ratio
      startDate = $cs.start; endDate = $cs.end; needAuditPush = $cs.push
    }
    $contracts[$cs.key] = [long]$c.id
    if ($cs.mode -eq 'ACTIVE') {
      Sign-ContractFull $contracts[$cs.key] $cs.amt $cs.name | Out-Null
    } elseif ($cs.mode -eq 'SIGNING_COMM') {
      $signRes = Api 'operator' 'POST' "/api/v1/contracts/$($contracts[$cs.key])/start-sign" @{
        comment = '请基建、审计、财务三方并行会签，并抄送分管校领导'; ccRoles = @('LEADER')
      }
      $cWf = [long]$signRes.wfInstanceId
      # 财务处已同意；基建处发起临时沟通征询审计处（演示挂起中+待反馈！）
      Sign-Task $cWf 'finance' '财务处已核实校园平安专项预算余额充足，同意签约' | Out-Null
      $admTask = Get-PendingTask $cWf 'admin'
      Api 'admin' 'POST' "/api/v1/workflows/tasks/$($admTask.id)/communicate" @{
        targetRoles = @('AUDIT'); comment = '请审计法务处确认消防联动验收质保期按2年还是1年约定？'
      } | Out-Null
    }
  }

  # 第 14 份合同：补充协议草稿（关联主合同 C5 笃志楼），留作草稿待发起会签演示
  $c14 = Api 'operator' 'POST' '/api/v1/contracts' @{
    projectId = $projects['p4']; counterpartyId = $parties[6]; parentContractId = $contracts['c5']
    contractName = '笃志楼智慧教室讲台及中控桌补充协议'; originalAmount = 220000; maxPayRatio = 85
    startDate = '2026-06-10'; endDate = '2026-08-25'; needAuditPush = 0
  }
  $contracts['c14'] = [long]$c14.id

  # =========================================================================
  # 7. 合同变更签证（共 12 条：原有 1 条 + 新增 11 条，覆盖 <10万 / 10~50万 / >=50万）
  # =========================================================================
  Write-Host '=== 7. 写入合同变更签证分级会签（共 12 条） ==='
  $changeSpecs = @(
    @{ c='c4';  type='VISA';       amt=80000;  reason='文博楼四层阅览室增设消防应急疏散指示灯及防火阀'; mode='APPROVED'; assessed=75000 },
    @{ c='c4';  type='DEDUCT';     amt=125000; reason='原方案屋面旧冷却塔利旧修复，核减新购风冷机组费用'; mode='APPROVED'; assessed=125000 },
    @{ c='c5';  type='VISA';       amt=65000;  reason='笃志楼报告厅增补高清录播机位桥架与声学漫反射板'; mode='APPROVED'; assessed=60000 },
    @{ c='c6';  type='SUPPLEMENT'; amt=140000; reason='本立楼同声传译室增配2套无线导览及AI语音评测主机'; mode='APPROVED'; assessed=130000 },
    @{ c='c7';  type='VISA';       amt=45000;  reason='道生楼城建模型室增设激光切割机独立防爆排风罩'; mode='APPROVED'; assessed=45000 },
    @{ c='c8';  type='SUPPLEMENT'; amt=240000; reason='工程实训楼三层机器人实训室增容三相动力电缆及母线槽'; mode='APPROVED'; assessed=220000 },
    @{ c='c9';  type='VISA';       amt=180000; reason='文盛苑5栋与6栋地下热水主干管腐蚀严重，追加保温管更换'; mode='APPROVED'; assessed=165000 },
    @{ c='c2';  type='SUPPLEMENT'; amt=520000; reason='博学楼一至三层公共教室批量升级4K智慧护眼大屏（>=50万校领导终审）'; mode='APPROVED'; assessed=520000 },
    @{ c='c11'; type='VISA';       amt=160000; reason='文新园食堂冷库顶板发现渗水，增补食品级防潮保温层'; mode='PENDING_PARALLEL' },
    @{ c='c8';  type='SUPPLEMENT'; amt=550000; reason='工程实训楼新增低空经济与大数据算力机柜配电改造（>=50万待校领导终审）'; mode='PENDING_LEADER' },
    @{ c='c11'; type='VISA';       amt=90000;  reason='申报补增排烟管道镀锌板厚度（缺监理签证单被审计驳回）'; mode='REJECTED' }
  )
  foreach ($chg in $changeSpecs) {
    $res = Api 'operator' 'POST' '/api/v1/contract-changes' @{
      contractId = $contracts[$chg.c]; changeType = $chg.type; changeAmount = $chg.amt
      reason = $chg.reason; isPriceVisa = 1; needAuditConfirm = 1
    }
    $wfId = [long]$res.wfInstanceId
    if ($chg.mode -eq 'APPROVED') {
      Sign-ChangeFull $wfId $chg.amt "审计法务处复核定额并测算核定 $($chg.assessed) 元" $chg.assessed
    } elseif ($chg.mode -eq 'PENDING_PARALLEL') {
      Sign-Task $wfId 'audit' '已核实冷库渗水现场照片，测算金额 150000 元，提交基建与财务并行会签' @{ assessedAmount = 150000; needAuditConfirm = 1 } | Out-Null
    } elseif ($chg.mode -eq 'PENDING_LEADER') {
      Sign-Task $wfId 'audit' '已核定大额增容测算 520000 元，需报分管校领导终审' @{ assessedAmount = 520000; needAuditConfirm = 1 } | Out-Null
      Sign-Task $wfId 'admin' '基建与后勤处同意实训楼配电增容变更' | Out-Null
      Sign-Task $wfId 'finance' '财务处核对实训专项结余充足，同意提交校领导终审' | Out-Null
    } elseif ($chg.mode -eq 'REJECTED') {
      $t = Get-PendingTask $wfId 'audit'
      Api 'audit' 'POST' "/api/v1/workflows/tasks/$($t.id)/reject" @{ comment = '缺少设计变更通知单与监理现场实测签章，驳回重报' } | Out-Null
    }
  }

  # =========================================================================
  # 8. 施工入校报备（共 12 条：原有 1 条 + 新增 11 条）
  # =========================================================================
  Write-Host '=== 8. 写入施工人员入校报备（共 12 条） ==='
  $entrySpecs = @(
    @{ p='p3';  c='c4';  unit='武汉光谷建工集团有限公司'; leader='陈志强'; phone='13871003001'; loc='文博楼（图书馆）1-6层及屋面机房'; period='2026-04-16 至 2026-08-25'; sum='消防喷淋主管拆换与中央空调机组吊装入校'; approve=$true;  id1='420111198403152211'; id2='420106199107224432'; plate='鄂A·71H02' },
    @{ p='p4';  c='c5';  unit='湖北光谷智能教学装备有限公司'; leader='胡伟'; phone='13871003002'; loc='笃志楼2-4层智慧教室'; period='2026-04-22 至 2026-08-20'; sum='智慧黑板、功放与空调联控施工人员设备进场'; approve=$true;  id1='420102198811043319'; id2='420107199305186614'; plate='鄂A·92K15' },
    @{ p='p5';  c='c6';  unit='湖北楚风建筑装饰工程有限公司'; leader='孙明'; phone='13871003003'; loc='本立楼3-5层语言实训中心'; period='2026-04-28 至 2026-08-25'; sum='吸音墙板安装及网络布线人员入校'; approve=$true;  id1='420115198609105528'; id2='420111199502117736'; plate='鄂A·35M88' },
    @{ p='p6';  c='c7';  unit='湖北楚风建筑装饰工程有限公司'; leader='李刚'; phone='13871003004'; loc='道生楼1-2层设计工坊'; period='2026-05-03 至 2026-08-28'; sum='展厅照明轨道与除尘管道施工进场'; approve=$true;  id1='420104198706238817'; id2='420103199208091125'; plate='鄂A·61P20' },
    @{ p='p7';  c='c8';  unit='武汉东湖机电安装工程有限公司'; leader='周涛'; phone='13871003005'; loc='工程实训楼A栋1-3层'; period='2026-05-08 至 2026-09-15'; sum='通风柜安装及高低压配电柜增容施工班组入校'; approve=$true;  id1='420111198201189941'; id2='420106199012272253'; plate='鄂A·58D66' },
    @{ p='p8';  c='c9';  unit='武汉光谷建工集团有限公司'; leader='刘建国'; phone='13871003006'; loc='文盛苑学生公寓2/5/6/9/10栋'; period='2026-05-12 至 2026-08-30'; sum='暑期学生公寓热水管网与卫生间翻新施工队入校'; approve=$true;  id1='420111198505121234'; id2='420105199404163361'; plate='鄂A·88K12' },
    @{ p='p9';  c='c10'; unit='武汉智汇厨房环保设备有限公司'; leader='罗勇'; phone='13871003007'; loc='文景园食堂1-3层后厨'; period='2026-05-16 至 2026-08-20'; sum='油烟净化主机吊装与防滑地坪铺设班组进场'; approve=$true;  id1='420114198907304472'; id2='420102199603255589'; plate='鄂A·27C91' },
    @{ p='p10'; c='c11'; unit='武汉东湖机电安装工程有限公司'; leader='何斌'; phone='13871003008'; loc='文新园食堂（勤仁坡东侧）'; period='2026-05-22 至 2026-09-10'; sum='燃气联锁传感器与冷库双回路电缆施工进场'; approve=$true;  id1='420112198310086694'; id2='420106199109147712'; plate='鄂A·43F37' },
    @{ p='p11'; c='c12'; unit='武汉绿茵体育设施工程有限公司'; leader='马磊'; phone='13871003009'; loc='风雨操场及标准400米田径场'; period='2026-05-26 至 2026-08-28'; sum='跑道铣刨摊铺设备与看台防水作业人员入校'; approve=$true;  id1='420116198604198823'; id2='420111199311289935'; plate='鄂A·19T54' },
    @{ p='p1';  c='c2';  unit='湖北华电智慧电气有限公司'; leader='陈峰'; phone='13871003010'; loc='博学楼1-3层智慧教室'; period='2026-06-02 至 2026-07-30'; sum='二批次4K智慧护眼大屏运输安装团队入校报备'; approve=$false; id1='420107198902112237'; id2='420103199506034458'; plate='鄂A·80E11' },
    @{ p='p12'; c='c13'; unit='武汉江城消防安全工程有限公司'; leader='郑凯'; phone='13871003011'; loc='大学生活动中心礼堂及行政楼'; period='2026-06-12 至 2026-10-30'; sum='消防联动主机勘察与前期物料运输人员入校'; approve=$false; id1='420104198508275569'; id2='420111199201196671'; plate='鄂A·65W73' }
  )
  foreach ($es in $entrySpecs) {
    $en = Api 'operator' 'POST' '/api/v1/site/entries' @{
      projectId = $projects[$es.p]; contractId = $contracts[$es.c]; contractorName = $es.unit
      siteLeader = $es.leader; leaderPhone = $es.phone; workLocation = $es.loc
      planPeriod = $es.period; workSummary = $es.sum
      workers = @(
        @{ name = $es.leader; gender = '男'; idCard = $es.id1; trade = '现场负责人'; phone = $es.phone; plateNo = $es.plate },
        @{ name = "$($es.leader.Substring(0,1))师傅"; gender = '男'; idCard = $es.id2; trade = '特种作业电工/焊工'; phone = '13971008899'; plateNo = $es.plate }
      )
    }
    if ($es.approve) {
      Sign-Task ([long]$en.wfInstanceId) 'admin' '后勤保卫处已核验人员健康证、特种作业证及车辆通行路线，同意入校' | Out-Null
    }
  }

  # =========================================================================
  # 9. 开工及动火/临水临电许可（共 13 条：原有 2 条 + 新增 11 条）
  # =========================================================================
  Write-Host '=== 9. 写入开工、动火及临水临电许可（共 13 条） ==='
  $permitSpecs = @(
    @{ p='p3';  c='c4';  type='START_WORK';       unit='武汉光谷建工集团有限公司'; loc='文博楼（图书馆）屋面及管井'; hazard='正式开工'; start='2026-04-18'; end='2026-08-25'; leader='陈志强'; phone='13871003001'; content='施工围挡、消防通道标识及安全技术交底已核查到位，申请开工'; approve=$true },
    @{ p='p3';  c='c4';  type='HOT_WORK';         unit='武汉光谷建工集团有限公司'; loc='文博楼屋面冷水机组钢构支架'; hazard='一级动火（电焊）'; start='2026-05-05'; end='2026-05-08'; leader='陈志强'; phone='13871003001'; content='钢构支架电焊作业，配4具干粉灭火器及专职安全员全程旁站'; approve=$true },
    @{ p='p4';  c='c5';  type='START_WORK';       unit='湖北光谷智能教学装备有限公司'; loc='笃志楼2-4层'; hazard='错峰开工'; start='2026-04-24'; end='2026-08-20'; leader='胡伟'; phone='13871003002'; content='利用周末及暑期错峰施工，不影响经管学部正常教学'; approve=$true },
    @{ p='p5';  c='c6';  type='TEMP_POWER_WATER'; unit='湖北楚风建筑装饰工程有限公司'; loc='本立楼3层配电箱接驳点'; hazard='临电380V/30kW'; start='2026-04-30'; end='2026-07-30'; leader='孙明'; phone='13871003003'; content='接驳三级漏保临时施工配电箱，每日收工拉闸上锁'; approve=$true },
    @{ p='p7';  c='c8';  type='TEMP_POWER_WATER'; unit='武汉东湖机电安装工程有限公司'; loc='工程实训楼A栋配电室'; hazard='临电380V/60kW'; start='2026-05-10'; end='2026-08-20'; leader='周涛'; phone='13871003005'; content='实训楼停电倒闸与临时施工电源接驳，持高压电工证操作'; approve=$true },
    @{ p='p8';  c='c9';  type='START_WORK';       unit='武汉光谷建工集团有限公司'; loc='文盛苑学生公寓2/5/6/9/10栋'; hazard='暑期集中开工'; start='2026-05-15'; end='2026-08-30'; leader='刘建国'; phone='13871003006'; content='宿舍区封闭围挡与垃圾清运路线已通过后勤保卫处审定'; approve=$true },
    @{ p='p8';  c='c9';  type='TEMP_POWER_WATER'; unit='武汉光谷建工集团有限公司'; loc='文盛苑5栋北侧主水阀井'; hazard='临水DN50接驳'; start='2026-05-18'; end='2026-08-25'; leader='刘建国'; phone='13871003006'; content='单独加装施工水表计量，严禁占用消防栓水源'; approve=$true },
    @{ p='p9';  c='c10'; type='HOT_WORK';         unit='武汉智汇厨房环保设备有限公司'; loc='文景园食堂三层排烟竖井'; hazard='一级动火（气割）'; start='2026-05-20'; end='2026-05-23'; leader='罗勇'; phone='13871003007'; content='旧排烟风管气割拆除，已彻底清理油垢并铺设防火毯'; approve=$true },
    @{ p='p11'; c='c12'; type='START_WORK';       unit='武汉绿茵体育设施工程有限公司'; loc='风雨操场与田径运动场'; hazard='封闭施工开工'; start='2026-05-28'; end='2026-08-28'; leader='马磊'; phone='13871003009'; content='田径场周边设安全警示线，避开第二十一届运动会档期'; approve=$true },
    @{ p='p10'; c='c11'; type='HOT_WORK';         unit='武汉东湖机电安装工程有限公司'; loc='文新园食堂（勤仁坡东侧）后厨'; hazard='一级动火（电焊）'; start='2026-06-14'; end='2026-06-16'; leader='何斌'; phone='13871003008'; content='燃气报警联锁支架焊接，须先确认燃气总阀关闭与气体检测达标'; approve=$false },
    @{ p='p6';  c='c7';  type='TEMP_POWER_WATER'; unit='湖北楚风建筑装饰工程有限公司'; loc='道生楼一层东侧强电井'; hazard='临电220V/15kW'; start='2026-06-15'; end='2026-08-15'; leader='李刚'; phone='13871003004'; content='创意工坊除尘风机调试临时用电申请'; approve=$false }
  )
  foreach ($ps in $permitSpecs) {
    $pm = Api 'operator' 'POST' '/api/v1/site/permits' @{
      projectId = $projects[$ps.p]; contractId = $contracts[$ps.c]; permitType = $ps.type
      applyUnit = $ps.unit; location = $ps.loc; hazardLevel = $ps.hazard
      planStart = $ps.start; planEnd = $ps.end; leaderName = $ps.leader
      leaderPhone = $ps.phone; content = $ps.content
    }
    if ($ps.approve) {
      Sign-Task ([long]$pm.wfInstanceId) 'admin' '现场安全防护与旁站措施核查合格，签发施工许可' | Out-Null
    }
  }

  # =========================================================================
  # 10. 竣工联合验收（共 12 条：8 条 PASS + 2 条 RECTIFY + 2 条在途会签）
  # =========================================================================
  Write-Host '=== 10. 写入竣工联合验收三方会签（共 12 条） ==='
  $accSpecs = @(
    @{ key='a1';  p='p3';  c='c4';  r=2L;             date='2026-08-26'; scope='文博楼（图书馆）消防喷淋压力试验与中央空调制冷联合验收'; mode='PASS'; rect='已补齐屋面管井防火封堵，复验合格' },
    @{ key='a2';  p='p4';  c='c5';  r=$repairs['p4']; date='2026-08-22'; scope='笃志楼20间智慧教室多媒体、护眼照明与空调联控竣工验收'; mode='PASS'; rect=$null },
    @{ key='a3';  p='p5';  c='c6';  r=$repairs['p5']; date='2026-08-26'; scope='本立楼3-5层同声传译及语音实训室声学指标与终端验收'; mode='PASS'; rect=$null },
    @{ key='a4';  p='p6';  c='c7';  r=$repairs['p6']; date='2026-08-29'; scope='道生楼建筑模型室显色照明与除尘系统噪声检测验收'; mode='PASS'; rect=$null },
    @{ key='a5';  p='p7';  c='c8';  r=$repairs['p7']; date='2026-09-16'; scope='工程实训楼A栋通风柜风速与三相配电满载联合验收'; mode='PASS'; rect='配电柜相序标识已按要求补齐' },
    @{ key='a6';  p='p8';  c='c9';  r=$repairs['p8']; date='2026-08-31'; scope='文盛苑学生公寓2/5/6/9/10栋热水循环及卫浴闭水试验验收'; mode='PASS'; rect=$null },
    @{ key='a7';  p='p9';  c='c10'; r=$repairs['p9']; date='2026-08-21'; scope='文景园食堂三层油烟净化排放检测及后厨防滑地坪验收'; mode='PASS'; rect=$null },
    @{ key='a8';  p='p11'; c='c12'; r=$repairs['p11'];date='2026-08-29'; scope='风雨操场看台淋水防渗及400米塑胶跑道物理指标验收'; mode='PASS'; rect=$null },
    @{ key='a9';  p='p10'; c='c11'; r=$repairs['p10'];date='2026-09-11'; scope='文新园食堂燃气自动切断联锁与冷库配电初验'; mode='RECTIFY'; rect='冷库备用回路切换延时超2秒、烟道支架间距偏大，限5日内整改复验' },
    @{ key='a10'; p='p1';  c='c1';  r=$null;          date='2026-09-05'; scope='博学楼北侧地下管廊及检查井阶段性完工核验'; mode='RECTIFY'; rect='2号检查井井盖高程偏高2cm需返工调平' },
    @{ key='a11'; p='p1';  c='c2';  r=$null;          date='2026-10-15'; scope='博学楼多媒体与智慧护眼大屏到货安装联合验收'; mode='PENDING' },
    @{ key='a12'; p='p10'; c='c11'; r=$repairs['p10'];date='2026-09-18'; scope='文新园食堂燃气联锁与冷库配电整改复验申请'; mode='PENDING' }
  )
  $acceptances = @{}
  foreach ($as in $accSpecs) {
    $payload = @{
      projectId = $projects[$as.p]; contractId = $contracts[$as.c]
      acceptanceDate = $as.date; scopeSummary = $as.scope
    }
    if ($null -ne $as.r) { $payload['repairId'] = $as.r }
    if ($as.rect) { $payload['rectifications'] = $as.rect }
    $ac = Api 'operator' 'POST' '/api/v1/site/acceptances' $payload
    $acceptances[$as.key] = [long]$ac.id
    if ($as.mode -eq 'PASS') {
      Sign-AcceptanceFull ([long]$ac.wfInstanceId) 'PASS' $as.rect
    } elseif ($as.mode -eq 'RECTIFY') {
      Sign-AcceptanceFull ([long]$ac.wfInstanceId) 'RECTIFY' $as.rect
    } else {
      # 留作在途联合验收：审计处已签，等待基建处与财务处签署结论
      Sign-Task ([long]$ac.wfInstanceId) 'audit' '审计法务处已核对隐蔽工程验收资料，待基建处与财务处现场复验定论' | Out-Null
    }
  }

  # =========================================================================
  # 11. 付款申请 Phase A（结算审定前的预付款与进度款，含部分核减、待拨付、取消待付、在途沟通）
  # =========================================================================
  Write-Host '=== 11. 写入预付款与进度款（含投控部分核减、取消待付、沟通挂起） ==='
  # P1: 文盛苑公寓预付款 75万 -> PAID
  $pay5 = Api 'operator' 'POST' '/api/v1/payments' @{
    contractId = $contracts['c9']; payStage = 'ADVANCE'; applyAmount = 750000
    invoiceNo = 'FP-2026-101'; idempotencyKey = 'whc-pay-05'; fundSource = 'SELF_FUNDED'
    needAuditPush = 0; remark = '文盛苑学生公寓焕新工程开工预付款（20%）'
  }
  Sign-PaymentFull ([long]$pay5.wfInstanceId) 750000
  Api 'finance' 'POST' "/api/v1/payments/$($pay5.id)/settle" @{ comment = '网银拨付文盛苑预付款' } | Out-Null

  # P2: 文博楼进度款 300万 -> 投控核减至 280万（释放 20万冻结！）-> PAID
  $pay6 = Api 'operator' 'POST' '/api/v1/payments' @{
    contractId = $contracts['c4']; payStage = 'PROGRESS'; applyAmount = 3000000
    invoiceNo = 'FP-2026-102'; idempotencyKey = 'whc-pay-06'; fundSource = 'FISCAL'
    needAuditPush = 1; remark = '文博楼（图书馆）消防与暖通一期进度款计量申请'
  }
  Sign-PaymentFull ([long]$pay6.wfInstanceId) 2800000 2800000 '核减未安装到位的屋面风管保温及重复计量项 20 万元'
  Api 'finance' 'POST' "/api/v1/payments/$($pay6.id)/settle" @{ comment = '按投控核定价 280 万元完成拨付' } | Out-Null

  # P3: 笃志楼进度款 120万 -> PAID
  $pay7 = Api 'operator' 'POST' '/api/v1/payments' @{
    contractId = $contracts['c5']; payStage = 'PROGRESS'; applyAmount = 1200000
    invoiceNo = 'FP-2026-103'; idempotencyKey = 'whc-pay-07'; fundSource = 'FISCAL'
    needAuditPush = 1; remark = '笃志楼20间智慧教室设备到货及安装进度款'
  }
  Sign-PaymentFull ([long]$pay7.wfInstanceId) 1200000
  Api 'finance' 'POST' "/api/v1/payments/$($pay7.id)/settle" @{ comment = '国库集中支付笃志楼进度款' } | Out-Null

  # P4: 本立楼进度款 90万 -> PAID
  $pay8 = Api 'operator' 'POST' '/api/v1/payments' @{
    contractId = $contracts['c6']; payStage = 'PROGRESS'; applyAmount = 900000
    invoiceNo = 'FP-2026-104'; idempotencyKey = 'whc-pay-08'; fundSource = 'FISCAL'
    needAuditPush = 0; remark = '本立楼语音实训室声学装修完工进度款'
  }
  Sign-PaymentFull ([long]$pay8.wfInstanceId) 900000
  Api 'finance' 'POST' "/api/v1/payments/$($pay8.id)/settle" @{ comment = '完成本立楼进度款拨付' } | Out-Null

  # P5: 文景园食堂进度款 75万 -> 投控核减至 70万（释放 5万冻结！）-> PAID
  $pay9 = Api 'operator' 'POST' '/api/v1/payments' @{
    contractId = $contracts['c10']; payStage = 'PROGRESS'; applyAmount = 750000
    invoiceNo = 'FP-2026-105'; idempotencyKey = 'whc-pay-09'; fundSource = 'SELF_FUNDED'
    needAuditPush = 1; remark = '文景园食堂油烟净化设备进场与地坪施工进度款'
  }
  Sign-PaymentFull ([long]$pay9.wfInstanceId) 700000 700000 '核减超报防滑地坪面积及临时拆除费 5 万元'
  Api 'finance' 'POST' "/api/v1/payments/$($pay9.id)/settle" @{ comment = '完成文景园食堂70万元进度款拨付' } | Out-Null

  # P6: 风雨操场进度款 140万 -> PAID
  $pay10 = Api 'operator' 'POST' '/api/v1/payments' @{
    contractId = $contracts['c12']; payStage = 'PROGRESS'; applyAmount = 1400000
    invoiceNo = 'FP-2026-106'; idempotencyKey = 'whc-pay-10'; fundSource = 'FISCAL'
    needAuditPush = 1; remark = '风雨操场看台防渗及跑道底层摊铺进度款'
  }
  Sign-PaymentFull ([long]$pay10.wfInstanceId) 1400000
  Api 'finance' 'POST' "/api/v1/payments/$($pay10.id)/settle" @{ comment = '完成风雨操场140万元进度款拨付' } | Out-Null

  # P7: 工程实训楼一期进度款 80万 -> APPROVED -> 财务取消待付释放冻结（演示新功能！）
  $pay11 = Api 'operator' 'POST' '/api/v1/payments' @{
    contractId = $contracts['c8']; payStage = 'PROGRESS'; applyAmount = 800000
    invoiceNo = 'FP-2026-107'; idempotencyKey = 'whc-pay-11'; fundSource = 'FISCAL'
    needAuditPush = 0; remark = '工程实训楼一期进度款（收款账户户名变更，待付前取消）'
  }
  Sign-PaymentFull ([long]$pay11.wfInstanceId) 800000
  Api 'finance' 'POST' "/api/v1/payments/$($pay11.id)/cancel-approved" @{
    comment = '核对收款方基本户变更函，取消本次待付并释放冻结额度 80 万元，请换开回执重报'
  } | Out-Null

  # P8: 道生楼进度款 65万 -> APPROVED（留作待财务拨付，供演示「确认拨付」或「取消待付」！）
  $pay12 = Api 'operator' 'POST' '/api/v1/payments' @{
    contractId = $contracts['c7']; payStage = 'PROGRESS'; applyAmount = 650000
    invoiceNo = 'FP-2026-108'; idempotencyKey = 'whc-pay-12'; fundSource = 'SELF_FUNDED'
    needAuditPush = 0; remark = '道生楼建筑模型室照明与除尘设备完工进度款（已审待拨付）'
  }
  Sign-PaymentFull ([long]$pay12.wfInstanceId) 650000

  # P9: 工程实训楼重报进度款 95万 -> 投控核减至 90万 -> 停在基建/财务并行会签且财务发起临时沟通（待反馈！）
  $pay13 = Api 'operator' 'POST' '/api/v1/payments' @{
    contractId = $contracts['c8']; payStage = 'PROGRESS'; applyAmount = 950000
    invoiceNo = 'FP-2026-107'; idempotencyKey = 'whc-pay-13'; fundSource = 'FISCAL'
    needAuditPush = 1; remark = '工程实训楼通风柜与强电增容重报进度款（复用已释放发票 FP-2026-107）'
  }
  Sign-Task ([long]$pay13.wfInstanceId) 'audit' '投控复核强电桥架工程量，核定 90 万元（核减 5 万元）' @{ approvedAmount = 900000; deductReason = '核减未隐蔽验收的辅助支架 5 万元' } | Out-Null
  $finPayTask = Get-PendingTask ([long]$pay13.wfInstanceId) 'finance'
  Api 'finance' 'POST' "/api/v1/workflows/tasks/$($finPayTask.id)/communicate" @{
    targetRoles = @('OPERATOR'); comment = '请经办人确认该笔 90 万元款项是走实验室安全财政专项还是自筹资金？'
  } | Out-Null

  # P10: 文新园食堂进度款 60万 -> 停在分管校领导（>=50万）终审！
  $pay14 = Api 'operator' 'POST' '/api/v1/payments' @{
    contractId = $contracts['c11']; payStage = 'PROGRESS'; applyAmount = 600000
    invoiceNo = 'FP-2026-109'; idempotencyKey = 'whc-pay-14'; fundSource = 'SELF_FUNDED'
    needAuditPush = 0; remark = '文新园食堂燃气联锁及冷库配电一期进度款（待校领导终审）'
  }
  Sign-Task ([long]$pay14.wfInstanceId) 'audit' '核定计量金额 60 万元无误' | Out-Null
  Sign-Task ([long]$pay14.wfInstanceId) 'admin' '基建与后勤处复核进度达标，同意支付' | Out-Null
  Sign-Task ([long]$pay14.wfInstanceId) 'finance' '财务处复核自筹资金余额充足，呈报分管校领导终审' | Out-Null

  # =========================================================================
  # 12. 工程结算与审计（共 11 条：6 条 APPROVED + 2 条在途 + 3 条 REJECTED 重报历史）
  # =========================================================================
  Write-Host '=== 12. 写入工程结算送审、推送审计与审定（共 11 条） ==='
  # 先制造 3 条因高估冒算被审计处驳回的初版送审记录（体现真实高校结算核减过程）
  foreach ($rej in @(
    @{ c='c4';  acc='a1'; sub=4200000; why='初版结算书重复计取屋面旧冷却塔拆除费，驳回重新编报' },
    @{ c='c5';  acc='a2'; sub=1860000; why='未附20间智慧教室隐蔽管线竣工图，驳回补齐后重送' },
    @{ c='c10'; acc='a7'; sub=1100000; why='防滑地坪面积超实测值12%，驳回按实测核减后重报' }
  )) {
    $s = Api 'operator' 'POST' '/api/v1/settlements' @{
      contractId = $contracts[$rej.c]; acceptanceId = $acceptances[$rej.acc]
      submittedAmount = $rej.sub; retentionRate = 3; retentionDueDate = '2027-08-31'; needAuditPush = 1
    }
    $t = Get-PendingTask ([long]$s.wfInstanceId) 'audit'
    Api 'audit' 'POST' "/api/v1/workflows/tasks/$($t.id)/reject" @{ comment = $rej.why } | Out-Null
  }

  # 6 条正式审定通过（APPROVED）的工程结算
  # 1) C4 文博楼（现价 420+7.5-12.5 = 415万）：送审 412万 -> 审定 400万，质保 3%=12万，到期 2027-08-26
  $st4 = Api 'operator' 'POST' '/api/v1/settlements' @{
    contractId = $contracts['c4']; acceptanceId = $acceptances['a1']
    submittedAmount = 4120000; retentionRate = 3; retentionDueDate = '2027-08-26'; needAuditPush = 1
  }
  Api 'audit' 'POST' "/api/v1/settlements/$($st4.id)/push-audit" @{ auditFeedback = '已推送校审计处复核工程量清单' } | Out-Null
  Sign-SettlementFull ([long]$st4.wfInstanceId) 4040000 4000000 3 '2027-08-26' '审计审减12万元，审定造价400万元，预留3%质保金12万元'

  # 2) C5 笃志楼（现价 180+6 = 186万）：送审 182万 -> 审定 175万，质保 3%=5.25万，到期 2026-12-01（已到期可返还！）
  $st5 = Api 'operator' 'POST' '/api/v1/settlements' @{
    contractId = $contracts['c5']; acceptanceId = $acceptances['a2']
    submittedAmount = 1820000; retentionRate = 3; retentionDueDate = '2026-12-01'; needAuditPush = 1
  }
  Api 'audit' 'POST' "/api/v1/settlements/$($st5.id)/push-audit" @{ auditFeedback = '推送复核智慧教室设备品牌与安装清单' } | Out-Null
  Sign-SettlementFull ([long]$st5.wfInstanceId) 1770000 1750000 3 '2026-12-01' '审计审定175万元，核减7万元，质保金5.25万元'

  # 3) C6 本立楼（现价 140+13 = 153万）：送审 150万 -> 审定 144万，质保 3%=4.32万，到期 2026-12-10（已到期）
  $st6 = Api 'operator' 'POST' '/api/v1/settlements' @{
    contractId = $contracts['c6']; acceptanceId = $acceptances['a3']
    submittedAmount = 1500000; retentionRate = 3; retentionDueDate = '2026-12-10'; needAuditPush = 1
  }
  Sign-SettlementFull ([long]$st6.wfInstanceId) 1460000 1440000 3 '2026-12-10' '审定语音室改造造价144万元，预留3%质保金4.32万元'

  # 4) C9 文盛苑学生公寓（现价 380+16.5 = 396.5万）：送审 390万 -> 审定 378万，质保 3%=11.34万，到期 2027-08-31
  $st9 = Api 'operator' 'POST' '/api/v1/settlements' @{
    contractId = $contracts['c9']; acceptanceId = $acceptances['a6']
    submittedAmount = 3900000; retentionRate = 3; retentionDueDate = '2027-08-31'; needAuditPush = 1
  }
  Api 'audit' 'POST' "/api/v1/settlements/$($st9.id)/push-audit" @{ auditFeedback = '暑期宿舍焕新重点工程结算已推送审计' } | Out-Null
  Sign-SettlementFull ([long]$st9.wfInstanceId) 3820000 3780000 3 '2027-08-31' '审计复核5栋公寓工程量，审定378万元，核减12万元'

  # 5) C10 文景园食堂（现价 110万）：送审 106万 -> 审定 102万，质保 3%=3.06万，到期 2027-08-21
  $st10 = Api 'operator' 'POST' '/api/v1/settlements' @{
    contractId = $contracts['c10']; acceptanceId = $acceptances['a7']
    submittedAmount = 1060000; retentionRate = 3; retentionDueDate = '2027-08-21'; needAuditPush = 1
  }
  Sign-SettlementFull ([long]$st10.wfInstanceId) 1035000 1020000 3 '2027-08-21' '审定文景园食堂翻新造价102万元，质保金3.06万元'

  # 6) C12 风雨操场（现价 220万）：送审 215万 -> 审定 205万，质保 3%=6.15万，到期 2026-11-30（已到期）
  $st12 = Api 'operator' 'POST' '/api/v1/settlements' @{
    contractId = $contracts['c12']; acceptanceId = $acceptances['a8']
    submittedAmount = 2150000; retentionRate = 3; retentionDueDate = '2026-11-30'; needAuditPush = 1
  }
  Sign-SettlementFull ([long]$st12.wfInstanceId) 2080000 2050000 3 '2026-11-30' '审定风雨操场翻新造价205万元，核减10万元，质保金6.15万元'

  # 2 条在途工程结算（1 条 AUDIT_SENT 在初审阶段，1 条 PRELIM_DONE 在基建/财务并行会签阶段）
  $st7 = Api 'operator' 'POST' '/api/v1/settlements' @{
    contractId = $contracts['c7']; acceptanceId = $acceptances['a4']
    submittedAmount = 1120000; retentionRate = 3; retentionDueDate = '2027-08-29'; needAuditPush = 1
  }
  Api 'audit' 'POST' "/api/v1/settlements/$($st7.id)/push-audit" @{ auditFeedback = '道生楼建筑模型室改造结算已推送审计核价' } | Out-Null

  $st8 = Api 'operator' 'POST' '/api/v1/settlements' @{
    contractId = $contracts['c8']; acceptanceId = $acceptances['a5']
    submittedAmount = 2780000; retentionRate = 3; retentionDueDate = '2027-09-16'; needAuditPush = 1
  }
  Api 'audit' 'POST' "/api/v1/settlements/$($st8.id)/push-audit" @{ auditFeedback = '工程实训楼强电与通风柜结算已推送审计' } | Out-Null
  Sign-Task ([long]$st8.wfInstanceId) 'audit' '初审造价 272 万元，提交基建与财务并行复核' @{ prelimAmount = 2720000; auditFeedback = '初审核减6万元，待基建与财务复核确认最终审定价' } | Out-Null

  # =========================================================================
  # 13. 结算尾款与质保金返还支付 + 正式立项修缮销项（验收 PASS 闭环！）
  # =========================================================================
  Write-Host '=== 13. 写入结算尾款、质保金返还与验收销项闭环 ==='
  # C5 笃志楼：审定 175万 - 质保 5.25万 - 已付 120万 = 结算尾款 49.75万（PAID）+ 质保金 5.25万（PAID，100% 结清！）
  $pay15 = Api 'operator' 'POST' '/api/v1/payments' @{
    contractId = $contracts['c5']; payStage = 'SETTLEMENT'; applyAmount = 497500
    invoiceNo = 'FP-2026-110'; idempotencyKey = 'whc-pay-15'; fundSource = 'FISCAL'
    needAuditPush = 1; remark = '笃志楼智慧教室改造工程结算尾款（扣留3%质保金后）'
  }
  Sign-PaymentFull ([long]$pay15.wfInstanceId) 497500
  Api 'finance' 'POST' "/api/v1/payments/$($pay15.id)/settle" @{ comment = '完成笃志楼结算尾款拨付' } | Out-Null

  $pay16 = Api 'operator' 'POST' '/api/v1/payments' @{
    contractId = $contracts['c5']; payStage = 'RETENTION'; applyAmount = 52500
    invoiceNo = 'FP-2026-111'; idempotencyKey = 'whc-pay-16'; fundSource = 'FISCAL'
    needAuditPush = 0; remark = '笃志楼智慧教室改造质保期满复验无缺陷，申请返还3%质保金'
  }
  Sign-PaymentFull ([long]$pay16.wfInstanceId) 52500
  Api 'finance' 'POST' "/api/v1/payments/$($pay16.id)/settle" @{ comment = '质保到期核验无误，全额返还质保金5.25万元' } | Out-Null

  # C4 文博楼：审定 400万 - 质保 12万 - 已付 280万 = 尾款 108万（APPROVED 待财务拨付！）
  $pay17 = Api 'operator' 'POST' '/api/v1/payments' @{
    contractId = $contracts['c4']; payStage = 'SETTLEMENT'; applyAmount = 1080000
    invoiceNo = 'FP-2026-112'; idempotencyKey = 'whc-pay-17'; fundSource = 'FISCAL'
    needAuditPush = 1; remark = '文博楼（图书馆）消防与暖通工程结算尾款（已会签通过，待财务拨付）'
  }
  Sign-PaymentFull ([long]$pay17.wfInstanceId) 1080000

  # C12 风雨操场：质保到期（2026-11-30），质保金返还 6.15万（PENDING 停在审计核价，演示质保金在途会签！）
  Api 'operator' 'POST' '/api/v1/payments' @{
    contractId = $contracts['c12']; payStage = 'RETENTION'; applyAmount = 61500
    invoiceNo = 'FP-2026-113'; idempotencyKey = 'whc-pay-18'; fundSource = 'FISCAL'
    needAuditPush = 0; remark = '风雨操场与跑道翻新质保期满，申请返还3%质保金（待审计核验）'
  } | Out-Null

  # 对已完成竣工联合验收 PASS 的 4 个正式立项修缮单执行销项闭环
  foreach ($rk in @('p4', 'p5', 'p9', 'p11')) {
    Api 'admin' 'POST' "/api/v1/repairs/$($repairs[$rk])/close" @{
      closeRemark = '三方竣工联合验收合格（PASS），并已完成工程结算审定，修缮隐患正式销项'
    } | Out-Null
  }

  # 触发一次 Outbox 投递，让审计与付款事件呈现真实的 SENT 状态
  Api 'admin' 'POST' '/api/v1/outbox/dispatch' | Out-Null

  # =========================================================================
  # 14. 强制全库 0 误差对账验证！
  # =========================================================================
  $reconcile = Api 'admin' 'GET' '/api/v1/ledgers/reconcile'
  Write-Host "=== 14. 全库对账结果：consistent=$($reconcile.consistent), checkedContracts=$($reconcile.checkedContracts), checkedLedgers=$($reconcile.checkedLedgers), issues=$($reconcile.issues.Count) ==="
  if (-not $reconcile.consistent -or $reconcile.issues.Count -ne 0) {
    throw "对账发现差异：$($reconcile | ConvertTo-Json -Depth 6)"
  }
} finally {
  if ($proc -and -not $proc.HasExited) {
    Stop-Process -Id $proc.Id -Force -ErrorAction SilentlyContinue
  }
}

Write-Host '=== 15. MySQL 8.4 各业务表实测记录数 ==='
& $MysqlExe -h $MysqlHost -P $MysqlPort -u $MysqlUser $Database -e @"
SELECT 'project_info' AS tbl, COUNT(*) AS cnt FROM project_info
UNION ALL SELECT 'counterparty', COUNT(*) FROM counterparty
UNION ALL SELECT 'repair_report', COUNT(*) FROM repair_report
UNION ALL SELECT 'procurement_record', COUNT(*) FROM procurement_record
UNION ALL SELECT 'contract_info', COUNT(*) FROM contract_info
UNION ALL SELECT 'contract_change', COUNT(*) FROM contract_change
UNION ALL SELECT 'site_entry_apply', COUNT(*) FROM site_entry_apply
UNION ALL SELECT 'site_permit_apply', COUNT(*) FROM site_permit_apply
UNION ALL SELECT 'completion_acceptance', COUNT(*) FROM completion_acceptance
UNION ALL SELECT 'project_settlement', COUNT(*) FROM project_settlement
UNION ALL SELECT 'payment_apply', COUNT(*) FROM payment_apply
UNION ALL SELECT 'fund_ledger', COUNT(*) FROM fund_ledger
UNION ALL SELECT 'wf_instance', COUNT(*) FROM wf_instance
UNION ALL SELECT 'wf_task (PENDING/COMM)', COUNT(*) FROM wf_task WHERE status IN ('PENDING','COMMUNICATING')
UNION ALL SELECT 'wf_coordination (PENDING)', COUNT(*) FROM wf_coordination WHERE status='PENDING'
UNION ALL SELECT 'outbox_event', COUNT(*) FROM outbox_event;
"@
Write-Host '=== ALL WENHUA COLLEGE SHOWCASE DATA SEEDED & VERIFIED (0 ERROR) ==='
