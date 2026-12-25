-- 科普文章图片独立登记，所有图片对象不可变，撤回仅取消读者授权。
create table health_article_image (
    id uuid primary key,
    uploaded_by uuid not null references account(id),
    media_type varchar(16) not null check(media_type in ('image/png','image/jpeg')),
    digest char(64) not null check(digest ~ '^[0-9a-f]{64}$'),
    byte_size integer not null check(byte_size between 1 and 8388608),
    width integer not null check(width between 1 and 4096),
    height integer not null check(height between 1 and 4096),
    created_at timestamptz not null default clock_timestamp(),
    check(width::bigint * height <= 8000000)
);
alter table health_article add column cover_image_id uuid references health_article_image(id);
comment on table health_article_image is '科普文章专用不可变图片登记';
comment on column health_article_image.id is '图片唯一编号';
comment on column health_article_image.uploaded_by is '实际上传管理员';
comment on column health_article_image.media_type is '规范化图片媒体类型';
comment on column health_article_image.digest is '规范化图片SHA256摘要';
comment on column health_article_image.byte_size is '规范化图片字节数';
comment on column health_article_image.width is '图片宽度像素';
comment on column health_article_image.height is '图片高度像素';
comment on column health_article_image.created_at is '图片登记时间';
comment on column health_article.cover_image_id is '封面图片编号';
