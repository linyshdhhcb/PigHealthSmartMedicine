alter table reminder_delivery add column failed_at timestamptz;
create index reminder_failure_page on reminder_delivery(failed_at desc,id) where state='FAILED';
create index index_failure_page on index_job(finished_at desc,id) where state='FAILED';
