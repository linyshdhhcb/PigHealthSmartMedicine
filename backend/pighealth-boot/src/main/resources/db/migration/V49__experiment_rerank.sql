alter table citation_sample drop constraint citation_sample_method_check;
alter table citation_sample add constraint citation_sample_method_check
 check(method in ('BM25','VECTOR','RRF','RERANK'));
