-- F29 平台健康科普文章；与知识库文件、检索索引完全独立。
create table health_article (
    id uuid primary key default gen_random_uuid(),
    title varchar(120) not null check(btrim(title) <> ''),
    category varchar(32) not null check(category in ('疾病防控','饲养管理','生物安全','营养健康','兽医科普','其他')),
    summary varchar(300) not null check(btrim(summary) <> ''),
    body text not null check(btrim(body) <> '' and char_length(body) <= 30000),
    source varchar(300) not null check(btrim(source) <> ''),
    status varchar(16) not null default 'DRAFT' check(status in ('DRAFT','PUBLISHED','WITHDRAWN','ARCHIVED')),
    created_by uuid not null references account(id),
    updated_by uuid not null references account(id),
    created_at timestamptz not null default clock_timestamp(),
    updated_at timestamptz not null default clock_timestamp(),
    published_at timestamptz,
    row_version bigint not null default 1 check(row_version > 0),
    check(status <> 'PUBLISHED' or published_at is not null)
);
create index health_article_public_order on health_article(published_at desc,id) where status='PUBLISHED';
create index health_article_admin_order on health_article(updated_at desc,id);
comment on table health_article is '健康科普文章';
comment on column health_article.id is '文章主键';
comment on column health_article.title is '文章标题';
comment on column health_article.category is '文章分类';
comment on column health_article.summary is '文章摘要';
comment on column health_article.body is '纯文本正文';
comment on column health_article.source is '资料来源';
comment on column health_article.status is '发布状态';
comment on column health_article.created_by is '创建人账号';
comment on column health_article.updated_by is '最近操作者账号';
comment on column health_article.created_at is '创建时间';
comment on column health_article.updated_at is '最近修改时间';
comment on column health_article.published_at is '最近发布时间';
comment on column health_article.row_version is '乐观锁版本';
