-- Restrict stored original types to the declared passive formats.
alter table public.knowledge_file add constraint knowledge_file_extension_check
check (extension in ('pdf','md','txt','docx','xlsx','pptx','csv','tsv','html','htm','json','xml','yaml','log','odt','epub','rtf'));
comment on column public.knowledge_file.extension is '通过类型校验的原件扩展名';
