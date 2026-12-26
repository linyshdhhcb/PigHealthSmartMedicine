# F28 场区设备与读数

当前场管理者在 Web 的 3D 智慧猪场打开「环境设备」。登记和录入都使用当前会话、场上下文和幂等键。仅支持手动导入，设备编码与栏位在登记后固定，现场协议接入需另行配置设备身份和来源映射。

- POST /api/v1/farms/{farm}/sensors 接收 code、penId、metric 和 maxAge。编码为 1–64 个字母、数字、点、横线或下划线，场内唯一。仅启用的场舍和栏位可登记。TEMPERATURE 使用摄氏度，HUMIDITY 使用相对湿度百分数。时效由管理者登记为 1–1440 分钟。
- POST /api/v1/farms/{farm}/sensors/{id}/samples 接收带时区的 sampledAt、reading 及 quality（VALID 或 SUSPECT）。未来时刻、超过三位小数和超出 0–100 的湿度均拒绝。相同采集时刻不能二次录入，重复请求重试使用原幂等键。
- GET /api/v1/farms/{farm}/sensors 按采集时间回看每台设备最新一条，迟到样本不覆盖新读数。位置已停用为 DISABLED，无读数为 UNKNOWN，达到时效为 STALE，其他根据质量显示 SUSPECT 或 RECENT。过期仍保留采集时间和原始质量供核查。数据时效不证明设备在线。

点击定位栏位后返回场区的 3D 或平面视图，复用当前授权快照。没有设备和实地尺寸时不生成模拟读数或虚构建筑坐标。
