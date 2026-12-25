# 07 健康科普图片及小程序阅读契约

基于原 F29 `/api/v1` 路由、文章状态机及原角色校验增量扩展，旧文章无封面仍可读。平台管理员可编辑/发布/撤回/归档；三个猪场角色只可在实际当前有效授权猪场阅读已发布文章，小程序同样使用真实 Bearer、X-Context-Version。

- `POST /platform/articles/images`：multipart `file`，Idempotency-Key，201 `{"imageId":"UUID"}`。支持真实 PNG、JPEG（.png/.jpg/.jpeg），输入最大4 MiB，单边4096、面积800万像素，重新编码不保留元数据，输出最大8 MiB。拒绝SVG、外链、脚本文件及不匹配媒体类型/签名。
- `GET /platform/articles/images/{imageId}/content`：平台管理员直接授权预览，不暴露桶路径或外部URL。
- `GET /farms/{farm}/articles/{articleId}/images/{imageId}/content`：只有有效猪场角色、文章已发布且图片当前属于正文或封面时返回规范化图片；撤回/归档即404。未登录401，非法上下文或角色按原系统校验拒绝。返回 image/png 或 image/jpeg，并设置 private,no-store、nosniff 及 sandbox CSP。
- 创建和编辑增加可空 `coverImageId`，正文仅 `![说明](article-image:UUID)` 为可显示图像；禁止通过Markdown引用其他图片协议。原始HTML仍仅作为文本。封面与正文合计最多20张不同图片，替代说明最多240字符且不含右方括号或换行。
- Summary、Detail增加 `coverImageId`（可空），Detail返回 `imageIds`（仅正文引用，去重）。客户端只可用服务端返回的ID及授权路径获取图片。
- 新图像限上传管理员引用；其他管理员可维护已关联的原文章图片。上传幂等，UUID由服务端生成；图片不允许通过请求传入对象路径、URL或任意文件ID。只复用MinIO私有桶的独立 `articles/images/` 命名空间并核验SHA256和长度。
- 目前不提供物理删除接口。撤回、替换封面或修改正文仅停止读者授权；保留原文件与审计，避免误删历史引用。未登记的存储对象无法通过接口读取。

V76增加独立图片登记表及文章封面外键；新增字段及表均具有中文注释，原文章、知识库数据及RAG检索不改动。阅读客户端不信任正文外链，原图需使用当前身份获取；文章不是专业诊疗替代或知识库自动发布。
