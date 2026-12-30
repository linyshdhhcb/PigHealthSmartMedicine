# 模型配置与运行边界

平台模型版本的最近 50 次调用按操作分组，探测与正式调用独立统计。成功率取 OK 次数除以该组记录数，耗时 P95 按升序取上整排名，包含失败耗时。输入字符数沿用服务端摘要，不能作为 Token 计量或费用凭据。无记录时不计算比率。

平台管理员在「模型配置」按用途新增版本。部署人员先登记服务地址，管理员再选择端点、填写模型标识、版本、允许的数据范围、输入字符上限及超时。嵌入模型另填实际向量维度。保存后先测试连接，再启用。复制同编码配置会生成新版本，既有构建继续引用原版本。启用新版本不会自动停用旧版本。

## 官网公开问答

[官网问答](portal.md)仅使用 `purpose=CHAT`、`permittedScope=PUBLIC`、`farmId=null` 且已通过探测、启用、服务端地址及凭证仍有效的版本。存在多个符合条件的版本时，按最近探测成功时间、版本号降序，再按标识升序选第一个。重新探测模型可能改变官网选用的版本。调用前按原模型权限和输入预算再次核验，生成期间模型停用或改选时仅返回公开资料。

官网连续对话使用已有对话端点的流式模式。服务端读取 SSE 内容增量，按完整引用行核验后推送，不输出模型思考过程。要求响应正常结束并包含结束标记，遇到工具请求、截断、超时、错误帧或不支持流式的端点时回到公开资料查阅。连接探测仍使用原来的非流式协议，通过探测后还须用官网验证流式兼容。单轮兼容接口保持原协议。

平台管理员启用公共对话模型后，已登录的普通账号也可触发该端点的计费调用。上线前核对服务商数据处理条件、预算及网关限流。停用所有公共对话模型即可保留检索并关闭生成。无需新环境变量或专属密钥，官网不使用场内模型、向量或重排服务。

## 服务端配置

使用 `scripts/dev.ps1` 时可按 [模板](../../deploy/.env.example) 在本机 `deploy/.env` 填写端点和对应密钥。显式设置 `PIGHEALTH_MODEL_ENDPOINTS='{}'` 可关闭本机硅基流动回退。配置其他服务时同步替换别名和密钥变量名。

`PIGHEALTH_MODEL_DEFAULT_REF` 必须与端点别名一致才会预填。新建时只有一个端点会自动选中，多个端点则在选择后填入该用途的 `PIGHEALTH_MODEL_CHAT_NAME`、`PIGHEALTH_MODEL_EMBEDDING_NAME` 或 `PIGHEALTH_MODEL_RERANK_NAME`。切换端点会重置模型名、向量维度（`PIGHEALTH_MODEL_DIMENSIONS`，1–16000）和超时秒数（`PIGHEALTH_MODEL_TIMEOUT_SECONDS`，1–120）。管理员端点列表返回 defaultName、defaultDimensions 和 defaultTimeout。复制时沿用原值。保存、测试和启用仍由管理员操作，重启不会改写已有版本。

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

## 本机硅基流动配置（Windows 开发环境）

如使用硅基流动，在 PowerShell 7.2+ 中运行以下命令，按提示录入临时 API Key（不回显）：

```powershell
pwsh -NoProfile -File scripts/configure-siliconflow-local.ps1
# 轮换本机凭据时显式加 -Replace
./scripts/dev.ps1
```

凭据使用当前 Windows 用户 DPAPI 加密保存在用户目录 `PigHealthSmartMedicine/siliconflow-key.dpapi`（LOCALAPPDATA 下），不进入仓库。启动脚本只在没有显式 `PIGHEALTH_MODEL_ENDPOINTS` 时加载该本机别名；部署系统预先提供的端点和密钥优先。其他系统继续使用环境变量配置。临时凭据到期后重新配置并重启，再进行模型探测。

| 用途 | 模型 ID | 实际兼容结果 |
| --- | --- | --- |
| CHAT | deepseek-ai/DeepSeek-V4.1-Flash | HTTP 200，正常 stop 结束 |
| EMBEDDING | Qwen/Qwen3-VL-Embedding-8B | HTTP 200，4096 维，2 条输入及索引回归 |
| RERANK | Qwen/Qwen3-VL-Reranker-8B | HTTP 200，2 条索引与评分 |

基础地址 `https://api.siliconflow.cn/v1`。2026-12-25 三个正式管理 API 探测均通过，主库启用的三项配置仅限 PUBLIC；无需修改 PostgreSQL 向量长度约束。未授权把本场私有资料或病例发送至该外部模型。模型配置记录不随 Git 复制，重新部署按管理 UI 创建、探测和启用。

隔离环境可运行 `python scripts/verify-siliconflow-rag.py --confirm-isolated-demo` 复现真实端点验证。仅允许新建隔离 QA 库，端口 18081，专用 MinIO 知识桶、独立索引目录，明确合成演示账号；脚本遇到既有模型/资料即停止。使用已登记的三个端点，自动执行两个虚构文档的复核/发布、检索、模型回答和权限负向对照，不是临床复核或生产质量评估。每次实际模型调用可能计费。

### V85 调用费用

平台调用日志返回 promptTokens、completionTokens 和字符串 costCny，缺值显示未知。配置 PIGHEALTH_MODEL_RATES 格式为 模型版本UUID:每百万输入单价:每百万输出单价，多条以英文分号分隔。人民币单价最多六位小数，仅适用输入输出两档固定价格。服务商 usage 缺失、总数不符或配置重复时不生成费用，不从字符数推算。嵌入接口只报输入时输出按零计算。历史记录不随配置重算，缓存折扣及阶梯价格须对账。

PIGHEALTH_REWRITE_ENABLED 默认 false。开启后仅普通多轮问题使用当前已授权对话模型独立执行 REWRITE，不发送业务事实。每次前后重新检查上下文，改写异常或无命中时回到原问与原授权范围，仍由证据决定回答。改写也按独立调用核算。
