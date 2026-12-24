# 牧知业务图标

[设计规范](ui-ux.md) · [浅色 40 px](previews/icons-light-40.png) · [深色 40 px](previews/icons-dark-40.png) · [浅色 72 px](previews/icons-light-72.png) · [深色 72 px](previews/icons-dark-72.png)

在 Web 的 `/icons` 切换尺寸和背景，点击文件名下载。三组各由一位 gpt-6.3-astra 子代理以 ultra 推理档绘制，分别为 farm_icons（前 10 枚）、clinical_icons（中间 10 枚）、platform_icons（最后 12 枚）。主代理统一规格、集成与验收。新增整套业务图标，原 Hugeicons 导航与旧 Logo 保留，无旧版同类套装。

透明画布 96 × 96，主体约在横向 9–87、纵向 8–86。左上受光，侧壁向右下延伸约 5 单位。主体、侧壁、暗面、高光分别用矢量形状构建。薄荷绿 #00B589、蓝 #3986F6、橙 #FFA32D、珊瑚红 #FF605D、紫 #8661EF 配瓷白高光。以 img 引用，避免全局改写 fill。编辑后保持文件名和 [中文映射](../../frontend/src/prototype/icons.ts) 同步。

已核对 32 份 XML、画布、内部引用与 ID，检查无脚本、位图和外链资源。Chromium 在浅深背景逐枚校验 40、72 px 加载尺寸，配中文标签检查轮廓、留白和裁切，192 px 用于放大检查。图标清单包含预留功能，开发顺序以[功能清单](../product/feature-list.md)为准。

| 入口 | 用途 | 可编辑源文件 |
| --- | --- | --- |
| 猪场管理 | 维护场区信息 | [farm.svg](../../frontend/public/icons/farm.svg) |
| 猪群档案 | 按批次查看存栏 | [herd.svg](../../frontend/public/icons/herd.svg) |
| 转栏调群 | 变更栏位 | [transfer.svg](../../frontend/public/icons/transfer.svg) |
| 健康巡检 | 记录现场检查 | [inspection.svg](../../frontend/public/icons/inspection.svg) |
| 异常上报 | 登记异常线索 | [incident.svg](../../frontend/public/icons/incident.svg) |
| 任务执行 | 回填任务结果 | [assignment.svg](../../frontend/public/icons/assignment.svg) |
| 防疫计划 | 查看计划日期 | [prevention.svg](../../frontend/public/icons/prevention.svg) |
| 个体档案 | 查看单头记录 | [animal.svg](../../frontend/public/icons/animal.svg) |
| 药品库存 | 核对药品余量 | [inventory.svg](../../frontend/public/icons/inventory.svg) |
| 环境监测 | 查看环境读数 | [sensor.svg](../../frontend/public/icons/sensor.svg) |
| 接诊队列 | 领取待处理事件 | [triage.svg](../../frontend/public/icons/triage.svg) |
| 病例管理 | 追踪病例进展 | [case.svg](../../frontend/public/icons/case.svg) |
| 会诊协作 | 邀请协作评阅 | [consultation.svg](../../frontend/public/icons/consultation.svg) |
| 复查回访 | 核验执行结果 | [followup.svg](../../frontend/public/icons/followup.svg) |
| 处方管理 | 查看专业处方记录 | [prescription.svg](../../frontend/public/icons/prescription.svg) |
| 兽药查询 | 查找药品资料 | [medicine.svg](../../frontend/public/icons/medicine.svg) |
| 疾病查询 | 查找疾病资料 | [disease.svg](../../frontend/public/icons/disease.svg) |
| 智能问答 | 发起知识提问 | [assistant.svg](../../frontend/public/icons/assistant.svg) |
| 引用溯源 | 定位依据段落 | [evidence.svg](../../frontend/public/icons/evidence.svg) |
| 辅助分析 | 整理待复核线索 | [analysis.svg](../../frontend/public/icons/analysis.svg) |
| 数据概览 | 查看业务趋势 | [dashboard.svg](../../frontend/public/icons/dashboard.svg) |
| 成员管理 | 配置分工 | [members.svg](../../frontend/public/icons/members.svg) |
| 角色权限 | 核对动作范围 | [permission.svg](../../frontend/public/icons/permission.svg) |
| 消息中心 | 查看待办提醒 | [inbox.svg](../../frontend/public/icons/inbox.svg) |
| 知识库 | 区分公共与场内资料 | [knowledge.svg](../../frontend/public/icons/knowledge.svg) |
| 文档入库 | 提交新版本 | [document.svg](../../frontend/public/icons/document.svg) |
| 专业复核 | 审核专业内容 | [review.svg](../../frontend/public/icons/review.svg) |
| 检索测试 | 检查证据命中 | [retrieval.svg](../../frontend/public/icons/retrieval.svg) |
| 模型配置 | 选择服务配置 | [model.svg](../../frontend/public/icons/model.svg) |
| 审计日志 | 追踪操作记录 | [audit.svg](../../frontend/public/icons/audit.svg) |
| 系统设置 | 调整系统参数 | [settings.svg](../../frontend/public/icons/settings.svg) |
| 个人中心 | 查看本人信息 | [profile.svg](../../frontend/public/icons/profile.svg) |
