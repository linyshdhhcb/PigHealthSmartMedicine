# V96 异常、病例与处置任务浏览器回归

2026-12-26 在本机 Chrome 中用 Playwright 操作 Web 端，使用回环端口 35796 和 38096 对应的独立演示库 `muzhi_qa_demo_fc52`。养殖员、管理者、主诊兽医与接任兽医分别登录。只对本轮新建的三条异常和病例操作。附件采用移动端联测同款单像素合成 PNG，未上传用户资料或调用外部服务。

## 实际执行

按下表分段操作，合计 **42 次成功业务写入**。包括两次上传，不计登录、选择猪场、查询、预览和只读断言。各阶段沿用首条记录的演练标识 `HX224910`，过程中没有直接写库。该结果与[其他场内浏览器回归](v96-field-browser.md)独立计数。

| 阶段 | 实际操作与核对 | 成功写入 |
|---|---|---:|
| 上报与判重 | 上报 `1B3B9B2C` 并上传虚构图片，分派后接诊，兽医预览并逐字节核对图片。另报 `2E3A95B8`，接诊后指向原上报判重，养殖员可回看原件进度。 | 8 |
| 转交与复核 | 原上报由兽医退回管理者，重新分派和接诊。关闭后由上报人申请复核，兽医重新接诊、新建 `PH-3`，填写现场事实与专业确认，拟定并签发 V1。 | 11 |
| 受阻与换版 | 养殖员开始执行，部分完成后附图报告受阻。兽医签发 V2，V1 不再允许正常完成。养殖员补传 V1 历史记录，核对复查按钮禁用、待核实数和图片内容，主诊核实后终止 V1 任务。 | 9 |
| 复查与重开 | 养殖员开始并完成 V2。主诊复查、结案、重开，病例号保留且轮次变为 2。另报 `81FA0C7F`，经分派接诊、关闭、申请复核、维持关闭，确认上报人看到最终反馈。 | 11 |
| 交接 | 管理者对 `PH-3` 请求复查并发起交接，接任兽医确认接收，病例详情显示新负责人及第 2 轮。 | 3 |

## 发现与修复

同一待办列表有两条“病例重新评估”。首次校验因标题不唯一而停止该步，未发起写操作。随后用当前病例和列表响应中的来源编号、待办编号、详情响应逐一核对，确认目标后完成最后三次写操作。

[复查映射](../../backend/pighealth-clinical/src/main/resources/mapper/clinical/FollowUpServiceMapper.xml)在重开或复查后继续跟进时写入带病例号的标题。[待办映射](../../backend/pighealth-system/src/main/resources/mapper/system/InboxServiceMapper.xml)只对旧的无编号病例标题，在列表和详情读取时按同一猪场、同一来源补充病例号，保留历史数据和权限条件。[后端回归](../../backend/pighealth-boot/src/test/java/com/linyi/pighealth/CaseReviewHandoverTest.java)同时检查新写入标题、历史列表与详情显示，以及查询不会修改旧标题。

更新服务后，管理者通过 Chrome 再次打开 `PH-3` 的待办，`--check-title PH-3` 验证列表和详情都带有病例号。没有回写旧标题。`CaseReviewHandoverTest` 与 `InboxCountsTest` 均通过。

## 复验方法

使用[浏览器脚本](../../frontend/tests/clinical-business-browser.py)与[场内浏览器脚本](../../frontend/tests/farm-business-browser.py)相同的环境设置。先核对前端代理与后端连接的实际隔离库。`PIGHEALTH_WEB_URL` 指向本机 Vite，`PIGHEALTH_QA_API_PORT` 指向本机后端，`PIGHEALTH_QA_WRITE` 填写确认过的 `muzhi_qa_demo_*` 库名，通过当前进程提供演示密码。脚本仅校验回环地址和演示库名格式，无法自动识别代理背后的实际数据库。

- 在全新隔离快照上执行 `python frontend/tests/clinical-business-browser.py`，完整脚本要求重开标题含病例号，核对来源后才允许交接。
- 已有演示记录可执行 `python frontend/tests/clinical-business-browser.py --check-title PH-3`。该模式登录管理者后只打开待办列表和详情，要求病例仍在待办首页。

上述 42 次是分段操作的实际回执，未在修复后的全新快照上再次执行整套写入。未验证微信真机、外部通知送达或高并发情形。
