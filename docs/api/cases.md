# F11 病例、会诊与方案

[桌面工作区](../design/previews/casebook.png) · [窄屏工作区](../design/previews/casebook-mobile.png) · [接口契约](field.openapi.yaml)

从接诊队列新建病例后，责任兽医打开「病例与会诊」，核对关联异常、巡检观察与更正、现场附件及当前存栏。管理者和报告人可从原异常查看阶段和专业确认状态。

- 记录现场事实和待核实项。可向本场另一名有效兽医发送限定目的与截止时间的会诊邀请。对方从待办进入，仅可查看该病例的资料、已签方案以及追加意见。意见提交完成待办，保留授权至撤销或到期。
- 责任兽医手工写入专业确认，无需模型。记录只追加。草稿绑定当前轮次最新确认、一个关联异常和批次位置版本，填写工作内容、反馈项、截止与复查时间。执行人留空将进入管理队列。
- 签发时复核病例版本、当前责任人、执行授权、期限、专业确认及原位置存栏版本。草稿不派单，签发与生成执行任务共用事务。修订须说明原因，新版生效前保留旧版。暂停、恢复和换版保留历史。
- 默认新病例评估提醒为建案后 24 小时，签发后按复查时间提醒。此为开发默认值。此前的紧急异常接诊时限不受影响。

## 调用约定

路径前缀为 /api/v1/farms/{farm}。GET /casebook 返回本人负责和受邀的病例，GET /cases 仍仅用于接诊关联。GET /cases/{id} 包含 sources、files、notes、consultations、plans 及责任兽医可用的 people。所有写操作携带幂等键、上下文版本和 If-Match。病例动作使用病例版本，方案动作使用方案版本并传 caseVersion。成功返回资源 UUID，刷新详情再继续。

### 责任兽医失权后的交接

管理者从消息中心打开待改派的病例待办。系统逐一核验仍关联的异常栏位和历次已签方案的目标栏位和[未结处方的执行栏位](prescriptions.md)。撤销授权、停用或到期导致责任范围不完整时，原兽医无法再查看病例。通过调整授权重新覆盖全部栏位时，尚未交接的病例可回到原负责人。

- 管理者调用 `GET /work-items/{id}/successors` 获取同场、已核验、完整覆盖病例的接任人，不返回本人。按待办版本调用 `POST /work-items/{id}/reassign`，传 memberId 和 reason。接任人必须与管理操作人不同。无合资格人选时先调整成员分工。
- 交接保留原始截止时间、已签方案和记录作者，追加 case_handover，更新待办轮次并通知接任人。原会诊撤销，旧草稿失效，在执行的处置方案暂停。管理者不因此获得临床详情权限，不能直接办结或取消病例。
- 接任人核对历史后，在本轮追加专业确认再拟定新方案。notes 中 currentConfirmation 表示本轮现任兽医在最近交接后作出的确认。处方和签发仍需核对最新确认，旧方案不能直接恢复。

### V65 会诊意见升级

Web、小程序与服务端同步升级。提交 OPINION 前以及重试原命令时，服务端核对同场、同病例、同一受邀兽医和当前有效的原邀请。缺失、到期、撤销或被替换均返回 404。意见与邀请关联，责任兽医和该意见作者可在有病例权限时查看对应 consultationId。旧意见不推断邀请归属。升级前未携带邀请编号的草稿不再允许展示或补传，需在当前有效邀请下重新填写。

### 病例展示期间的权限核对

Web 和微信病例详情展示前，主诊端按病例编号核对 `GET /cases/{id}/owner-access`，服务端按当前任职和完整栏位范围校验。客户端每 15 秒复核，单次最多展示 30 秒，计入请求耗时。切至后台、核验失败或超时会清除正文、照片和未提交表单。已保存的业务记录不受影响，现场端保存的草稿仍按补传规则重新核权。

### 会诊授权核对

受邀人进入病例时，Web 与小程序核对列表和详情中的邀请编号，再调用 `GET /cases/{id}/consultations/{invitation}/access`。只有对应猪场、病例和邀请的受邀兽医能读取 `consultationId` 与 `remainingMs`。越权、过期、撤销和错配均返回 404。再次邀请不会恢复旧链接。核对结果不能替代详情、附件和写操作自己的服务端授权。

[两端共用的检查逻辑](../../shared/consultation.ts) 每 15 秒重新核对一次，按服务端剩余时长和请求耗时安排清屏。检查失败时清空受邀内容。检查一直未返回时，最多保留到上次核对发起后 30 秒或授权截止时间，以较早者为准。受邀页面进入后台即收起正文，未保存的会诊意见会清空。小程序受邀照片只在页内展示，预览本地意见也要核验。服务端撤销后立即拒绝新请求，已经显示的页面在下次检查时更新，客户端定时器受设备调度影响。

### 病例操作

| POST 动作 | 参数 |
| --- | --- |
| cases/{id}/consultations | memberId、body、expiresAt |
| cases/{id}/revoke | consultationId |
| cases/{id}/notes | kind 为 FACT、QUESTION、CONFIRMATION 或 OPINION，body 为记录正文。OPINION 必须携带打开病例时的 consultationId |
| cases/{id}/plans | incidentId、locationVersion、body、feedbackRequired、dueAt、followUpDueAt，可选 memberId，修订传 reason |
| plans/{id}/sign 或 supersede | caseVersion，分别用于首次签发或替换现行版本 |
| plans/{id}/pause 或 resume | caseVersion、reason |

对 404 重新核对范围，412 刷新版本，409 检查现行方案和授权、存栏、期限。不要自动覆盖他人变更。

## 同一版本拆分执行任务

[窄屏拟定页](../design/previews/plan-steps.png) · [回填与复查](executions.md)

V41 保留已有方案和执行编号，原任务为序号 1。POST /cases/{id}/plans 的 body、feedbackRequired、dueAt、可选 memberId 仍对应首项。additionalTasks 按数组顺序追加同结构任务，最多 19 项。所有任务共用异常对象和专业确认，执行截止均须晚于当前时间且早于复查。未选执行人的任务由管理者分派。

读取病例时 plans 下的 additionalTasks 返回 ordinal、content、feedbackRequired、dueAt 和拟定时的 worker。实际执行人应以 tasks 的 worker 为准。执行端以任务 UUID 办理，使用版本与 ordinal 区分同一方案中的工作。不同执行人仅能读取自己获派的任务。

签发时一次创建全部任务和待办。完成一项不会提前结束方案。全部完成或逐项终止后才进入复查。位置变更一次暂停全部未完项，病例和方案各递增一次版本。暂停后恢复只重新派发暂停项，已完成项保持原状。
## 转栏后调整处置对象

[窄屏位置选择](../design/previews/transferred-plan.png)

V44 将来源异常与方案执行位置分别记录。责任兽医查看病例时按 incidentId 筛选 positions，可见原栏和从异常发生时间起通过同场、同批次转栏流水到达的在栏位置。支持连续转栏。单独入栏、跨批次重组和授权范围外的位置不作为转入候选。转栏流水只能说明存在关联，分栏、混栏后仍需现场核实具体对象。处方和防疫计划保留各自的核验流程。

拟定时发送 targetPenId 和该栏位的 locationVersion。未传 targetPenId 仅尝试原栏。多个候选或只有转入栏时要求手动选择，切换位置清空各步骤执行人。草稿与签发分别核验目标位置和人员权限。换版后按新栏生成执行待办，原版执行记录、附件与补录仍归原位置。方案返回 targetHouse、targetPen、targetPenId 和 locationVersion，历史版本使用签发前保存的位置，升级前未保存单独位置的版本回读原异常快照。
