# 0001 · 模块化单体与内嵌文档处理

状态为已采纳。适用范围为 V2 初始化架构。Spring Boot 版本后续由 [0003](0003-spring-boot-4.md) 更新。

## 背景

项目已有独立维护的 [JDocIndex](https://github.com/linyshdhhcb/JDocIndex)。V2 希望复用其文档处理能力，减少本地需要部署的服务。

## 决策

- 业务系统使用 JDK 25、Spring Boot 3.5 和 Maven 模块化单体。Web 由一个 Vue 工程承载不同角色，微信小程序独立构建。
- [knowledge 模块](../../../backend/pighealth-knowledge/pom.xml) 通过 Spring Boot Starter 内嵌 JDocIndex。处理任务交给专用执行器。在线问答编排归 ai 模块。
- PostgreSQL 17 和 pgvector 为持久化基础。当前 Starter 本地活动索引位于内存中，数据库仅启用了扩展。

## 影响和边界

[现有执行器](../../../backend/pighealth-knowledge/src/main/java/com/linyi/pighealth/knowledge/config/IndexConfiguration.java) 在单个应用实例内串行执行，队列容量为 16。它无法协调多个进程。多个实例不能同时写同一目录。任务积压、进程重启后的恢复和索引重建需在正式发布流程中处理。

文档处理成功仅表示形成待复核材料。后续发布流程应明确审核人、来源版本、可访问范围及失败时保留旧版的行为。在线问答要能追溯到当时授权的版本。

## 复审条件

需要跨实例扩容、共享索引或隔离解析资源时，先通过负载测试和恢复测试评估影响，再记录是否调整部署边界。
