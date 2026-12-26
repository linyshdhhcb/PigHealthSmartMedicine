alter table answer_run add column feedback text
  check (feedback is null or (status='COMPLETED' and feedback in ('HELPFUL','INCORRECT','CITATION','INCOMPLETE')));
comment on column answer_run.feedback is '会话所有者对完整回答的评价类别，空值表示未评价或已撤销';
