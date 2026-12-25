# 首版业务验收记录

对照 [PRD 第六节](../product/PRD.md) 与 [角色矩阵](../product/user-roles.md)。仅使用虚构数据。以下场景记录已验证的边界及尚需验证的部分，不以编译成功代替业务验收。

| 场景 | 已核实的证据 | 尚需覆盖 |
|---|---|---|
| 1 弱网与接诊 | [ConcurrentClaimIT](../../backend/pighealth-boot/src/test/java/com/linyi/pighealth/ConcurrentClaimIT.java) 用同一客户端事件重放两次，验证只有一个异常。两名有资格的值班兽医先分别读取，再用不同会话、相同版本并发接诊。成功响应、接诊事件、成功审计各一条，事件责任人与胜方匹配 | 微信真机断网、进程退出及恢复 |
| 2 跨场隔离 | [CrossFarmIT](../../backend/pighealth-boot/src/test/java/com/linyi/pighealth/CrossFarmIT.java) 上传并绑定 PNG，逐字节比对甲场兽医回读。切至平台及乙场后拒绝原病例、会话和附件路径，替换场号仍拒绝。切回甲场恢复访问，过期上下文读图被拒绝 | mixedEvidence 已覆盖两个场和公共库的同题对照、重排与生成输入、原文定位、病例草稿、切场拒绝、撤回遮蔽与复核通知。真实服务质量另验 |
| 3 改派与复查 | [FarmAccessTest](../../backend/pighealth-boot/src/test/java/com/linyi/pighealth/FarmAccessTest.java) 的 manualPlanLifecycle、positionChangeFreezesExecution、reassignPreservesDeadlineAndOldOwnerLosesAccess 覆盖阻塞、复查结案、重开、位置变更与旧负责人失权 | manualPlanLifecycle 已验证两名养殖人员实际交接、拒绝旧版、继续跟进后完成第三版两人独立任务并结案。待补真机离线回填 |
| 4 知识与离线 | catalogPublication、privatePublication、manualPlanLifecycle 分别覆盖知识版本切换与人工流程。modelFaults 使用本地 HTTP 桩覆盖错误引用拒答、重排 503 降级、生成超时后保留引用、排队后停用三类配置且无模型出站请求。mixedEvidence 还验证普通检索误选病例模型时不会调用该模型 | modelFaults 已验证原配置停用后同一会话手动改选对话 V2，仅调用新对话服务，原失败记录可查。Web 使用模拟数据验证回填与改选，小程序测试验证已有输入保护和迟到请求。真实模型质量与真机端到端回放仍待验证 |
| 5 管理与审计 | CrossFarmIT 拒绝平台身份读取业务对象。reportExports 覆盖平台脱敏审计下载及撤权 | 已核对接诊、专业确认、换版、受阻、改派、执行和结案的成功审计账号。mixedEvidence 已核对专业复核授权、复核人、发布、撤回和采纳审计，并验证平台仅能查看[脱敏错误](../api/operations.md)，不能读私有原件或发起私有任务重试 |

一次 Windows 全量回归中，EmbeddedIndexTest 报告 JDocIndex 解析进程退出时仍有子进程存活。同一环境原样重跑该测试通过。保留解析器的进程检查，原因尚未确定，如复现需记录进程树和解析器版本。

## 跨舍会诊

[CrossFarmIT](../../backend/pighealth-boot/src/test/java/com/linyi/pighealth/CrossFarmIT.java) 的 verifyConsultations 使用两舍、两份病例、同场不同服务区的兽医和 MinIO 测试图片。邀请前拒绝详情和下载。受邀后仅列出一份病例，允许下载匹配的照片、追加意见，拒绝原异常、另一病例及创建方案。授权核对响应只有邀请编号与剩余毫秒数，责任兽医不能代查。显式撤销和隔离库中将截止时间调至过去两种情况下，旧详情、授权核对、照片、待办、通知、追加意见均返回 404。再邀请后旧授权核对仍返回 404。

专项验证通过。Chromium 配合模拟接口验证会诊到期时关闭意见弹窗和清除正文、后台撤权后重新进入不恢复旧病例，核对 32 px 会诊图标及标签在浅深背景下的显示。小程序 61 项测试与构建通过，[会诊页面测试](../../miniapp/tests/consultation.test.mjs) 覆盖超时、撤权、到期、迟到响应、邀请替换、意见弹窗、草稿预览和照片清除。尚未在微信真机核验切后台与网络暂停。

## 服务区上报权限

`vetCanReportOnlyInServiceArea` 创建两个有存栏的场舍，让兽医和养殖人员仅负责一舍。兽医可上报一舍异常并读到本人标记。两人均无法从目录列出二舍，直接使用二舍编号上报返回 404，未生成提交回执，管理者仅能查到一舍的一条异常。小程序会话测试覆盖单一兽医身份提交、越区草稿拦截和代填巡检被拒。管理者单一身份沿用 Web。

## 问答切换前后台

Web 生产构建通过。使用 Chromium 和模拟接口，触发 visibilitychange 并调整页面可见状态，核对以下场景。

1. 打开原文后隐藏页面，回答正文和引用抽屉消失。后台撤回引用，再返回只显示撤回提示。
2. 在病例采纳抽屉修改记录并勾选确认。返回时重新读取会话、病例快照和引用。版本未变且引用有效时恢复编辑文字，确认框清空。
3. 再次隐藏并变更病例版本。返回后旧编辑内容未带入新版本。未模拟真实用户同时提交，提交结果以病例记录为准。

微信小程序通过 `npm --prefix miniapp test` 全部 34 项测试和生产构建。[助手生命周期测试](../../miniapp/tests/assistant.test.mjs) 编译实际页面脚本，用模拟生命周期和延迟请求检查引用、目录、提问和新会话。隐藏后返回，旧响应不能重新展示原文、清空新输入或触发额外刷新。微信真机切换和真实服务撤权仍需联调。

## 微信草稿恢复与补传

[会话测试](../../miniapp/tests/session.test.mjs) 使用模拟服务验证重新登录、断网、跨场同编号、病例责任转交、巡检改派、旧方案只读核对和主动补录。核验失败不得展示正文或发送业务写请求。[本地队列测试](../../miniapp/tests/outbox.test.mjs) 覆盖核验中途超过 24 小时的情形。尚未在真机上验证微信进程退出、存储回收与网络恢复。

[MobileReplayIT](../../backend/pighealth-boot/src/test/java/com/linyi/pighealth/MobileReplayIT.java) 在回环地址随机端口启动 Spring Boot。[Node 驱动](../../miniapp/tests/mobile-replay.mjs) 加载小程序的实际会话、现场和草稿模块，以内存存储及 fetch 适配 uni 接口。微信换码使用测试身份。异常和补充材料各在服务端成功提交后丢弃一次响应，随后分别查 submissions 和 command-receipts。检查以下结果。

- Web 会话仅查到一条异常、一条补充记录，业务编号一致。另一个账号无法读取任一回执。
- 上传合成 PNG 并绑定上报。小程序回读内容与原图逐字节一致，Web 会话可见同一附件编号。
- 旧版补充被拦截。同一事件编号换正文返回 KEY_REUSED，客户端冻结该条记录，不把原回执当成修订成功。

新增巡检计划后，养殖人员开始巡检与提交正常记录各丢弃一次成功响应。按原编号分别恢复任务和记录，核对任务从 PENDING 经 STARTED 到 DONE，只有一条关联记录，原待办关闭。兽医接诊后退回补充也丢弃成功响应，核对养殖人员收到唯一的 INFO 待办，提交补充后待办关闭且异常从 NEEDS_INFO 恢复为 IN_TRIAGE。

同一跨端测试通过 Web 会话完成派诊、专业确认及首次签发。接诊、退回补充和建案使用兽医 Web 令牌与小程序回执模块，各丢弃一次成功响应。三次均查回原异常编号，分别只发一次 POST。移动端对初版与换版的开始处置均模拟响应丢失，查询回执后以任务时间线中的 START 记录核对，再反馈执行进度。管理者将原栏全部存栏转到新栏，另一个同批次、仅通过独立入栏建立存栏的栏位无法被选为目标。兽医按转入位置换版，管理者向目标栏重新派发，原执行草稿普通提交被拦截。原执行人主动转换补录，模拟补录和新版执行各丢失一次响应，按新编号恢复。核对待核实数从 1 变为 0，新任务保持待执行。新版完成后旧版仍有未终止任务时，病例为 PAUSED，复查被拒绝。责任兽医终止旧任务后转为 REVIEW，再复查结案。Web 使用模拟数据核对旧任务标识、禁用复查按钮及 390 px 卡片宽度。

transferredPlanTargets 验证同批次多次分栏后只列出有权限的在栏位置，拒绝授权范围外和版本错误的目标。签发后原栏减员不影响新任务，目标栏变更会暂停执行。Chromium 使用模拟数据在 390 px 宽度验证[选择转入栏](../design/previews/transferred-plan.png)、清空原执行人和无候选提示。

## 处方位置核验

catalogPublication 使用合成目录记录测试原栏和转入栏两种处方。拒绝同批次但未发生关联转栏的目标。复核后原栏减员仍可查看目标栏待办，目标栏存栏变化后执行端隐藏明细并拒绝执行。旧存栏版本不能再次起草。Web 使用模拟数据验证 390 px 下选择新位置后执行人清空和候选切换。小程序测试覆盖旧详情迟到、确认期间过期及补传时目标不一致。

## 执行方法

移动端集成测试需要 Node 24 和项目依赖，先运行 `npm --prefix miniapp ci`。使用 JDK 25、启用 vector 的独立 PostgreSQL 测试库和隔离 MinIO。配置 DB_URL、DB_USER、DB_PASSWORD 以及 MINIO_ENDPOINT、MINIO_USER、MINIO_PASSWORD、MINIO_BUCKET。仅在当前终端或本地忽略文件提供密钥。全量回归使用可回滚测试事务，独立 IT 跨线程提交数据，必须另建名称以 muzhi_qa_race_ 开头的临时库并隔离对象存储。测试结束后按环境管理流程清理合成数据。

```powershell
$env:PIGHEALTH_DB_TEST = 'true'
$env:PIGHEALTH_INGEST_TEST = 'true'
mvn -f backend/pom.xml -Pqa-verify clean verify
# 切换 DB_URL 至上述临时库后执行
mvn -f backend/pom.xml -Pqa-it clean test "-Dtest=ConcurrentClaimIT,CrossFarmIT,MobileReplayIT,StorageRestoreIT" "-Dsurefire.failIfNoSpecifiedTests=false"
```

模型连接专项使用本地 HTTP 服务。ModelEndpointsTest 三项及 customProfiles、modelFaults、mixedEvidence 通过。覆盖端点配置错误、凭证隔离、重复 JSON 键和多段响应、超大索引、超时与降级。整理测试夹具后重跑 ModelEndpointsTest 和 customProfiles 四项通过。Web 生产构建通过，Chromium 模拟维度错误核对提示和启用禁用状态，390 px 抽屉内容无横向溢出，36 px 模型图标在浅深背景核对。没有调用真实模型。

V57 preventionHandover 测试两栏目标，覆盖停权、恢复后只回到待调整、再次失权、错误执行人、旧版本、重复交接、保留完成量与复查、原执行人访问拒绝。Chromium 模拟两栏交接，核对 If-Match 和两项目标版本，390 px 抽屉无横向溢出，防疫图标按 44 px 核对浅深背景。

V59–V60 专项通过 stockCorrections、stockCorrectionAfterIncident、animalTransfers、transferredPlanTargets、normalRecordAndStockRecheck。检查入栏调整、跨栏两端守恒、整笔冲销耳标归位、出栏冲销恢复状态、幂等及审计、后续流水和已报异常阻断。Web 构建通过，Chromium 模拟 390 px 转栏冲销，弹窗宽度与内容宽度均为 359 px，核对请求携带零头数、原因及 If-Match。未完成真机验证。

V58 专项通过 preventionHandover、caseSuccession、personalInboxAndHistory 和 executedPrescriptionHandover。新增断言检查病例和防疫交接审计，不含专业确认正文、处置要求或防疫复查说明。Web 生产构建通过，Chromium 模拟防疫交接的责任人前后编号，390 px 视口下抽屉可用宽度和内容宽度均为 374 px。

V56 的 activePrescriptionHandover、executedPrescriptionHandover 和 catalogPublication 验证执行中、执行完毕及资料变更暂停后三种交接路径，检查旧执行版本拒绝、收尾操作互斥、事件作者及原任务关闭。Chromium 使用模拟数据核对接任操作和 390 px 抽屉，处方图标按 44 px 核对浅深背景。

V55 的 caseSuccession 覆盖成员停用、管理端候选、越权拒绝、改派幂等、旧版本冲突、保留期限、接任人通知、旧方案暂停及重新确认。transferredPlanTargets 覆盖缩小权限后仍负责来源栏但不再覆盖目标栏的情况，待办自动转为待改派，恢复完整授权后重新可见。Chromium 模拟接口验证改派请求的成员和版本、390 px 弹窗无横向溢出。

后续 `3eb1c10` 和 `50af107` 单独验证主诊权限持续核对，后端 caseSuccession、transferredPlanTargets、consultationScope 通过，Web 与微信生产构建通过，小程序 63 项测试通过。Chromium 模拟核验期限届满、会诊弹窗关闭、切后台再撤销授权。未在真机模拟交接。

V53–V54 的 freezeCancelsDispatchOnlyForAffectedFarm 覆盖平台冻结、甲场读写拒绝、乙场访问、恢复后旧问答和提醒保持取消及重新提问。privatePublication 直接切换场状态验证私有资料任务中止、手动重试与后续发布。未实测第三方已接收请求的处理结果。

Web 在 `16c7274` 单独完成生产构建。Chromium 拦截 API 使用合成响应，按提交登录表单前的资源请求清单汇总登录页加载的 JS 文件大小（未压缩），949236 降至 648923 字节。最大脚本从 506642 降至 343416 字节。已复测工作台脚本请求失败提示、会诊到期及隐藏后撤权、趋势下钻与下载抽屉、冻结提醒在 1280 / 390 px 下无横向溢出。

V52 专项覆盖管理与兽医权限不跨场或跨舍叠加、未核验邀请拒绝后撤销重发、历史双岗保留饲养员权限。Chromium 模拟接口下检查授权确认，390 px 视口弹窗内容宽度与可用宽度均为 359 px，成员图标以 48 px 在浅深背景核对。核验依据是管理者确认，未连接外部执业登记系统。

V61 通过 stockReviewLifecycle、archiveChecksPendingWork、stockCorrections。核对无冲突拒绝申请、非管理者拒绝、幂等与重复、消息和待办、归档阻断、申请后出栏导致快照冲突、核实结案、审计及未追加更正流水。Web 构建通过。Chromium 模拟 API 在 390 px 下分别核对直接冲销、申请核查和提交核实，三次弹窗宽度与内容宽度均为 359 px。核查图标以 48 px 在浅深背景检查。

F24 catalogPublication 使用本地 HTTP 模型桩验证重排版本对照，核对题目、标注、构建、候选来源分组和基线模型。拒绝相同配置、用途错误、旧报告缺失候选、候选变更。Web 生产构建通过。Chromium 模拟 API 在 390 px 下验证旧报告复跑、排除病例专用配置、取消和确认对照、请求字段，面板可用宽和内容宽均为 350 px。未评估真实模型质量。

F16、F17 专项通过 customProfiles、modelFaults、mixedEvidence。使用本地 HTTP 模型桩验证截断响应探测失败且禁止启用，病例问答遇到 length、tool_calls、content_filter 及 refusal 保留 D1、K1 并丢弃正文。stop 及省略结束字段的兼容服务可正常返回。未声明结束原因时不能识别静默截断。Web 和微信构建通过，小程序 67 项通过。

提交 `429e08e` 通过 V67 全量验证。后端常规 59 项、隔离库集成 7 项、启动包 67 份迁移、Web 构建、小程序 67 项和微信 7 页构建通过。CrossFarmIT 验证原上传者收到过期编号，同场其他成员收到 404，同批有效图片可再次提交。Chromium 模拟 410 后核对图片标签、移除、保留正文和更新提交编号。小程序模拟巡检多图、存栏变化、旧列表项及响应丢失后的回执查询。尚未真机验证选图恢复。

F08、F09 Chromium 模拟接口验证 Web 收到空的成功响应后锁定原文、关闭再恢复、错误类型与 503 不重发、明确 404 后手动按相同正文和键重试，另核对过期图片替换。一次巡检填写两条异常，缺一条编号时保留表单，回查完整后关闭，全程仅一次 POST。双端生产构建与小程序 85 项通过。浏览器检查使用模拟数据。

F08、F09 回执专项通过 inspectionReceiptScope、inspectionAndIncidentsShareOneSubmission 和 MobileReplayIT。隔离库核对单次巡检生成两条异常、同键重试、回查结果一致、非本人和失权拒绝。小程序 85 项通过，含模拟错配任务、提交编号、类型、缺项、重复与无效异常编号。微信构建通过，跨端回放使用模拟微信 API。

F12、F20 处置反馈专项通过。小程序 84 项和微信生产构建通过。模拟核对离线仅保存原任务版本、附件保留、受阻草稿不刷新、同版本冲突、四类执行反馈回执动作及任务详情缺失时不重复发送。MobileReplayIT 以本地 HTTP 和模拟微信端验证响应丢失后的回执恢复及历史补录。未验证真机相机及存储回收。

F08、F09、F20 [工作页恢复测试](../../miniapp/tests/work-resume.test.mjs) 使用模拟微信生命周期覆盖相机返回并重排栏位、存栏版本变化、巡检改派、补充资格撤销、移除确认迟到、断网手动保存及拒绝访问时禁止保存。小程序 81 项通过，微信生产构建通过。真机相机及系统后台行为仍待核验。

F20 执行页恢复专项通过。小程序 74 项测试及生产构建通过。[页面测试](../../miniapp/tests/clinical-resume.test.mjs) 模拟相机返回时上传未结束、同一任务版本方案已暂停、离线后重试、执行资格失效、重复切后台及确认框迟到。MobileReplayIT 使用隔离库、MinIO、本机 HTTP 与模拟微信 API，对同一图片分别核对离开详情后禁止预览及原详情内正常预览。未验证真实设备相机和系统后台进程回收。

提交 `a1b8a3c` 在干净工作区通过 V68 全量验收。常规 59 项、集成 7 项、小程序 68 项，启动包核对 68 份迁移，Web 和微信 7 页生产构建通过。CrossFarmIT 连续两次执行待办调度，重授和到期各产生一条责任兽医通知，旧受邀人不可见，已答复再撤销无额外提醒。Chromium 模拟服务核对调整授权、暂停、退场的影响提示和 390 px 通知列表。未验证真机推送。

V68 consultationScope、caseSuccession、latestConfirmationControlsPlan、manualPlanLifecycle 及 CrossFarmIT 两项通过。两项原任职撤销一项后仍可追加意见。管理者整体重授同一栋舍后，旧授权、病例、照片、意见、待办与通知均不可用，新邀请可访问。隔离库临时模式使用三条旧邀请执行迁移，只有原任职仍在的邀请可读，后授任职和过期邀请均被排除，验证后回滚。

V67 隔离库 CrossFarmIT 和 StorageRestoreIT 共 3 项通过。retireOnlyAbandonedPhotos 验证不足 48 小时的配置不会清理、占用行跳过、已关联异常及保留期内照片仍在 MinIO、旧上传键返回 410、已回收编号不能绑定或查询回执。用存储故障替身模拟删除失败，确认退避期间不重试，随后切回真实 MinIO。模拟对象已删除但尚未登记成功后的重复请求，最终回收完成。仅手动调用隔离场测试，未在生产启用调度。

提交 `035f57f` 在干净工作区通过 V66 完整验收。常规 59 项、隔离库集成 6 项通过，启动包逐字节核对 66 份迁移。Web 与小程序生产构建通过，小程序 65 项测试通过并核对 7 页和 AppID。

latestConfirmationControlsPlan 验证同轮追加确认后只有最新一条生效，旧草稿签发失败且无任务，新版可签发，暂停后更新确认则无法恢复原方案。manualPlanLifecycle、caseSuccession、activePrescriptionHandover 回归通过。隔离库中 24 条当前确认按轮次分组无重复。Chromium 模拟响应验证旧草稿禁止签发、允许撤销和拟定新版，390 px 页面无横向溢出，48 px 病例图标浅深背景下与标题同行。

V65 通过 consultationScope、triageCase、caseSuccession 及隔离库 CrossFarmIT。验证缺失编号、撤销后原键重试、到期、再次邀请后复用旧编号被拒，原邀请有效时重复提交只产生一条意见。Web 生产构建和 Chromium 合成响应提交验证通过，32 px 会诊图标已核对浅深背景。微信构建与小程序 65 项测试通过，覆盖保存原邀请编号及同版本不同邀请的预览、补传拦截。未进行微信真机验证。

V64 通过 inspectionRevisionPreservesIssuedTasks、inspectionAndIncidentsShareOneSubmission 和 archiveChecksPendingWork。覆盖非管理者拒绝、派单时段冲突、目标变更拒绝、幂等与版本过期、旧任务截止时间和检查项、旧版回填、暂停改版及审计。Web 构建通过。Chromium 模拟接口下，390 px 视口的调整计划弹窗宽度与内容宽度均为 367 px。核对提交中的新检查项、原目标、执行人、时间继承、调整原因和 If-Match。52 px 巡检图标在浅深背景检查。field.openapi.yaml 的 55 条路径和 417 个本地引用解析通过。

V64 增量回归通过 ConcurrentClaimIT 三项和 FarmAccessTest 五项。inspectionTickRacesRevision 用两个调度线程与一个改版请求同时运行，核对旧版和新版各一项任务、各一条派单通知、对应期限 30 和 90 分钟。revisionCannotSkipDueInspection 验证原计划已到派发时间时禁止改版跳过该期。lateReportUsesObservedMovement 验证从 20 头变为 8 头后补报 17 头按原流水核对，当前上报则须说明差异。inspectionAndIncidentsShareOneSubmission 验证场长和养殖人员对快照流水编号的可见性。Web 构建通过，Chromium 模拟 390 px 视口，巡检记录详情抽屉可用宽度和内容宽度均为 367 px。

提交 `007dd21` 在干净工作区通过 V63 完整验收，后端常规 55 项、隔离库集成 5 项通过。启动包逐字节核对 63 份迁移，Web 生产构建、小程序 63 项测试、微信生产构建及 7 页与 AppID 核对通过。

batchLocationHistory 验证权限、无效游标、转栏生效时刻的精确查询、整笔翻页、冲销后回查、拆并去向及归档查询。隔离库从 V60 升级，验收后共 127 笔事件、146 条区间记录，其中正存栏区间 127 条。按场、批次、栏位、头数双向 EXCEPT ALL 核对当前区间与正余额，无差异、重叠或非正时长。Chromium 使用模拟响应验证已归档批次查询，390 px 抽屉无横向溢出，回查请求保留六位小数秒，两栏合计 20 头，48 px 批次图标在浅深背景核对。

V62 通过 managerInheritsReviewQueue、frozenSuccessionKeepsInboxOnly、stockReviewLifecycle、handoverNeedsAcceptanceAndIndependentReview、freezeCancelsDispatchOnlyForAffectedFarm、externalReminders 六项专项。复现并修复接任人收到待办却没有未读消息的问题。核对重复确认只产生一条接任通知、离任人失去读写权限、接任人可驳回并保留原申请人。停用原场长后紧急接任，已订阅的接任人在恢复后可见消息，冻结期间未生成对应外部提醒。

提交 `1ef1733` 在干净工作区通过 V60 验收。常规回归 51 项、隔离库集成测试 5 项通过，启动包逐字节核对 60 份迁移。Web 与微信生产构建通过，小程序通过 63 项测试并核对 7 页和 AppID。competingManagerSessionsCorrectOnce 使用同一场长两个登录会话并发更正，一次成功、一次 412，重试仍只有一笔更正。archiveChecksPendingWork 覆盖越权拒绝、清栏后待办阻断、取消任务后归档和暂停计划结束。Chromium 模拟清单刷新与提交，390 px 视口弹窗宽度及内容宽度均为 359 px，48 px 批次图标在浅深背景与标题对齐。

提交 `a29a93a` 在干净工作区通过 V57 验收。常规回归 48 项、隔离库集成测试 4 项均无失败、错误和跳过。启动包核对 57 份迁移和 Git 版本。Web 生产构建、小程序 63 项测试及生产构建通过，构建产物核对 7 页与指定 AppID。核对 pighealth-boot 的 Surefire 报告是否实际执行，不能只看 Maven 退出状态。

## 本地完整验收脚本

使用 PowerShell 7.2 及以上版本、JDK 25、Maven、Node 24、Git。先分别运行 `npm --prefix frontend ci` 和 `npm --prefix miniapp ci`。在独立终端配置本机 DB_URL、DB_USER、DB_PASSWORD 和专用测试对象存储的 MINIO_ENDPOINT、MINIO_USER、MINIO_PASSWORD、MINIO_BUCKET。两个数据库均需提前创建，账号具备迁移和使用 vector 的权限。禁止使用生产备份和真实附件。避免通过其他 Spring 配置或 JVM 参数覆盖测试连接。

- DB_URL 形如 `jdbc:postgresql://127.0.0.1:15432/muzhi_qa_example`，联测库必须使用独立的 muzhi_qa_race_ 前缀。MinIO 使用本机 HTTP 地址及明确端口。
- 从仓库根目录运行 `pwsh -NoProfile -File scripts/verify-local.ps1 -RaceDatabase muzhi_qa_race_example`。脚本不创建或删除数据库与存储桶。联测会提交合成业务记录，完成后按环境管理流程清理。
- 第一轮通过 qa-verify 配置，在每个模块的 target/qa-verify 下独立清理、编译、执行测试和打包。核对启动模块 Test 类的 Surefire XML 和测试数。第二轮通过 qa-it 配置在每个模块的 target/qa-it 下独立清理并重新编译，只选择 IT 类，保留首轮报告和 JAR。默认编译目录曾发现 ExportFixture.class 引用未解析的 ReportFiles，触发 NoSuchMethodError。两轮验收均避开默认编译目录，保留开发工具的编译输出。缺报告、有跳过、执行数量低于源码中直接声明的 @Test 数量或失败都不能通过。
- 核对 JAR 中所有 SQL 迁移与源码文件摘要，以及 git.properties 中的提交号和工作区改动标记。工作区存在改动时允许本地回归，正式对照要在干净工作区重新构建。
- 编译 Web，执行小程序测试与生产构建。检查微信 AppID、路由顺序及每个页面的脚本、模板和配置文件。未执行微信登录、上传或远程发布。
- 脚本不回显原始构建输出。排查失败时按上方单项命令复现，仅在本地检查 Surefire 报告，原始报告可能含模拟会话和请求内容。

## 数据与附件恢复演练

仅限本机合成联测环境。先执行完整验收，服务停写后在导出文件过期清理前运行 [恢复脚本](../../scripts/restore-drill.py)。使用本机 Docker 上下文和 Python 3，依赖 boto3（本次使用 1.35.53），如需安装仅在项目虚拟环境执行。复用联测的 MinIO 环境变量，知识桶默认 muzhi-knowledge，可通过 KNOWLEDGE_BUCKET 指定。密钥由当前终端提供，不写入脚本和报告。

```powershell
python scripts/restore-drill.py --container pighealth-v2-postgres-1 --database muzhi_qa_race_example
```

- 仅从指定联测库读取。使用源容器内的 pg_dump，备份暂存在内存。相同镜像启动无网络临时 PostgreSQL，数据目录为 512 MiB tmpfs。单事务还原后对照 public 下每张表的行数及排序后的行摘要，最后复查源库未发生数据变化。
- 依据还原库读取照片、公共与私有知识原件、已发布导出对象。优先使用源对象版本号，未启用版本控制时按 ETag 条件读取当前对象。V50 起三类对象均核验库内长度和 SHA-256，再对照复制前后字节和媒体类型。
- 临时桶中开启版本控制，每类首个对象模拟一次误覆盖，按首次写入版本号取回并重新写入。脚本退出时按本次写入的版本号清理临时对象，删除临时桶并停止自建容器。源桶版本策略保持不变。
- V68 恢复演练核对 94 张表（含 9 条 consultation_grant 关联）、72 张照片、28 份知识原件及 1 个导出文件。临时桶验证三类样本版本回滚。
- V67 恢复演练核对 93 张表、55 张保留照片、24 份知识原件、2 个导出文件，临时桶验证 3 类对象版本回滚。已回收编号与现场照片表无交集。
- V67 恢复演练核对 93 张表、62 张照片、26 份知识原件、2 个导出文件。临时桶验证三类样本版本回滚。
- V66 恢复演练核对 92 张表、49 张照片、22 份知识原件、1 个导出文件。源桶无版本，临时桶验证三类样本版本回滚。
- V63 恢复演练核对 92 张表、46 张照片、20 份知识原件、1 个导出文件。源桶无版本，临时桶验证三类样本版本回滚。
- V60 恢复演练核对 91 张表、44 张照片、18 份知识原件和 1 个导出文件。源桶无版本，临时桶验证三类样本版本回滚。
- V57 实测 91 张表、42 张现场照片、16 份知识原件、2 个导出文件，临时桶按版本恢复 3 类样本。CrossFarmIT 与 reportExports 分别验证照片和 CSV 在等长篡改、截短、追加均返回 409，还原后重新下载与原件一致。
- 源测试桶未启用版本控制。此演练未证明能从已损坏源桶还原旧副本，也未覆盖生产备份保留期、角色与授权恢复、异地灾备或密钥轮换。生产须另行保存一致时间点的数据库与对象版本清单、角色授权和密钥引用。
