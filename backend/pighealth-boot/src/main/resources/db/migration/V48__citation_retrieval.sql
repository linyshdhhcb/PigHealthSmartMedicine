-- Older answers have no recorded per-chunk retrieval evidence.
alter table message_citation add column retrieval text
 check(retrieval in ('BM25','VECTOR','BOTH'));
