# 0003 · Spring Boot 4 与 JSON 兼容

状态为已采纳，更新 [0001](0001-embedded-index.md) 中的 Spring Boot 版本，保持 JDK 25、模块化单体与内嵌文档处理边界。

## 背景

[Boot 安全公告](https://spring.io/security/cve-2026-59414/)和 [Framework 安全公告](https://spring.io/security/cve-2026-47884/)列出的 3.5.18 与 6.2.20 修复仅面向企业支持用户。为使用公开可获取且配套的修复，服务端整体升级到 Boot 4.1.3，采用其管理的 Framework 7.0.11、Netty 4.2 与 Reactor 版本。告警和复扫依据见[第 02 批执行记录](../execution-v92/02-dependencies.md)。

## 决策

- Boot 4.1.3 默认的 Tomcat 11.0.27 仍匹配 CVE-2026-118028。[Apache 公告](https://tomcat.apache.org/security-11.html)列出 11.0.29 的修复和 11.0.30 的后续修补。父 POM 用 `tomcat.version` 将内嵌 Core、EL 与 WebSocket 一并锁定至 11.0.30。后续 Boot 默认版本覆盖这些修复并通过复扫后可取消覆盖。
- 由[父 POM](../../../backend/pom.xml)管理 Spring 组件版本，使用 [Boot 4 的 MVC、MVC 测试、Flyway 模块](https://github.com/spring-projects/spring-boot/wiki/Spring-Boot-4.0-Migration-Guide)。MyBatis-Plus 核心和 Boot 4 Starter 保持同版。邮件网关直接使用 Angus 的 SMTP 异常分类，显式加入编译依赖。
- 按 [Boot 的 Jackson 迁移说明](https://docs.spring.io/spring-boot/reference/features/json.html)使用过渡模块，MVC 继续首选 Jackson 2。保留序列化约定、模型响应解析和 JDocIndex 材料校验。Jackson 3 保留给需要它的其他组件。
- 问答服务继续通过 [ModelTransport](../../../backend/pighealth-ai/src/main/java/com/linyi/pighealth/ai/integration/ModelTransport.java) 调用模型，移除无代码引用的 Spring AI 1.1 依赖。

## 影响和验证

执行 `mvn -f backend/pom.xml clean verify`。[兼容测试](../../../backend/pighealth-boot/src/test/java/com/linyi/pighealth/MvcJsonCompatibilityTest.java)检查 MVC 实际选取的读写转换器能否往返记录、时间、日期和模型 JSON 树。上线前还需在隔离库验证 Flyway、会话、权限和检索，核对最终 JAR 的依赖扫描结果。若出现不兼容，回退本批构建与配置并继续隔离受影响的旧版本，保留既有数据库迁移历史。

## 复审条件

Jackson 2 兼容模块已弃用。下一次升级 Boot 前，应先验证 Jackson 3 对 Web、问答、索引处理及既有 JSON 存量数据的读写兼容性，再移除过渡模块。
