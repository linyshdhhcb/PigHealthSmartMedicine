# 模型配置与运行边界

平台管理员在「模型配置」按用途新增版本。部署人员先登记服务地址，管理员再选择端点、填写模型标识、版本、允许的数据范围、输入字符上限及超时。嵌入模型另填实际向量维度。保存后先测试连接，再启用。复制同编码配置会生成新版本，既有构建继续引用原版本。启用新版本不会自动停用旧版本。

## 服务端配置

环境变量 `PIGHEALTH_MODEL_ENDPOINTS` 为一行 JSON，未配置时可使用文档入库、人工复核和关键词抽检。以下示例假定本机已有兼容服务，项目不会自动启动该服务。

```json
{"LOCAL":{"CHAT":"http://127.0.0.1:8000/v1/chat/completions","EMBEDDING":"http://127.0.0.1:8000/v1/embeddings","RERANK":"http://127.0.0.1:8000/rerank","keyRequired":false}}
```

服务端按单个 JSON 对象解析，未登记服务可使用 `{}`。每个别名必须至少填写一种用途，字段只接受 `CHAT`、`EMBEDDING`、`RERANK` 和布尔值 `keyRequired`，注意大小写。重复键、额外 JSON、未知字段或字符串 `"false"` 均会使启动失败，启动错误不回显配置内容。外部地址使用 HTTPS 完整路径。默认从进程环境读取 `PIGHEALTH_MODEL_<别名>_KEY` 作为 Bearer 密钥。不同凭证使用不同别名。请通过部署系统注入密钥，禁止写入版本库、URL、客户端或调用日志。登记或更改地址后重启，旧配置绑定的地址发生变化时须创建新版本并重新测试。

|用途|协议与校验|
|---|---|
|CHAT|OpenAI 兼容 messages，非流式，读取首个 message.content，检查结束原因与拒答标记|
|EMBEDDING|OpenAI 兼容 input 数组，按 index 还原并验证数量、维度和数值|
|RERANK|Cohere 兼容 query、documents、top_n，校验 results 的 index 与 relevance_score|

对话测试发送一条固定样例。嵌入与重排各用两条样例检查批量响应，重排另带查询。每次测试单独发出一次请求，可能产生服务费用。响应必须是单个 JSON 对象，字段不能重名。结果索引必须为整数，完整覆盖本次输入且不重复。测试失败自动停用该版本，Web 打开最近调用记录，查看 PROBE 错误码和排查建议。PUBLIC 仅供公共资料，FARM 和 CLINICAL 分别限定指定猪场的私有资料和临床场景。平台只向猪场返回已启用且就绪的授权版本摘要。

对话探测和正式调用共用结束校验。若服务返回 finish_reason，只接受 stop。显式 null、长度截断、工具调用和其他非正常结束记为 MODEL_INCOMPLETE。content_filter 或非空值的 message.refusal 记为 MODEL_FILTERED。两类结果即使包含正文也不会通过探测。为兼容旧服务，允许省略 finish_reason，此时无法从协议识别未声明的截断。服务应返回明确的结束原因。

超时按单个 HTTP 请求计算，等待响应头和读取正文共享同一时限。嵌入或重排失败时使用剩余检索结果。生成超时或配置停用后，本轮不保存模型正文，已检索到且仍有权限的引用可继续查阅。用户可改选同范围可用版本后重新提问，或继续人工处理。

## HTTP 接口

前缀 `/api/v1`。沿用会话、上下文版本和幂等键。动作请求带所读版本的 If-Match。

|方法|路径|内容|
|---|---|---|
|GET|/platform/model-endpoints|服务别名、用途、地址、是否需要凭证及是否就绪|
|GET / POST|/platform/model-profiles|配置列表或创建版本，返回新 ID|
|POST|/platform/model-profiles/{id}/probe、enable、disable|三个独立动作，返回更新后的配置，测试结果检查 verifiedAt|
|GET|/platform/model-profiles/{id}/calls|最近 50 次操作、结果、耗时、字符数与时间|
|GET|/farms/{farm}/model-profiles|当前猪场可用版本摘要|

创建示例

```json
{"code":"GUIDE","title":"手册检索","purpose":"EMBEDDING","endpointRef":"LOCAL","modelName":"local-embed","modelRevision":"v1","permittedScope":"PUBLIC","farmId":null,"dimensions":768,"maxInputChars":16000,"timeoutSeconds":30}
```
