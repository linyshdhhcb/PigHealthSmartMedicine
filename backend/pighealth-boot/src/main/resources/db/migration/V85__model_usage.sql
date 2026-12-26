alter table model_call add column prompt_tokens bigint check(prompt_tokens>=0),
 add column completion_tokens bigint check(completion_tokens>=0),
 add column cost_cny numeric(32,12) check(cost_cny>=0);
comment on column model_call.prompt_tokens is '服务商返回的输入令牌数';
comment on column model_call.completion_tokens is '服务商返回的输出令牌数';
comment on column model_call.cost_cny is '调用时按配置单价计算的人民币费用';
