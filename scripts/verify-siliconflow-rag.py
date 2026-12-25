"""Live provider contract smoke; only for a fresh, isolated loopback QA database."""
import argparse, getpass, os
import requests, uuid, time, datetime, json
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("--confirm-isolated-demo", action="store_true", required=True,
                    help="I have verified port 18081 points only to an empty QA database and isolated storage.")
parser.parse_args()
password = os.environ.get("PIGHEALTH_IMPORT_PASSWORD") or getpass.getpass("Isolated demo password: ")
API='http://127.0.0.1:18081/api/v1'
def session(login):
    s=requests.Session(); s.trust_env=False
    r=s.post(API+'/auth/sessions',json={'login':login,'password':password,'deviceKey':'rag-isolated-qa'},timeout=15);r.raise_for_status()
    s.headers.update({'Authorization':'Bearer '+r.json()['accessToken'],'X-Context-Version':'1'})
    return s
def req(s,m,path,expected=200,version=None,**kw):
    h={'Idempotency-Key':str(uuid.uuid4())}
    if version is not None:h['If-Match']='"'+str(version)+'"'
    r=s.request(m,API+path,headers=h,timeout=125,allow_redirects=False,**kw)
    if r.status_code!=expected:raise RuntimeError(f'{m} {path} expected {expected} actual {r.status_code} {r.text[:300]}')
    return r.json() if r.content else None
admin=session('demo_admin'); vet=session('demo_vet'); worker=session('demo_worker'); manager=session('demo_manager')
farm='a2740000-0000-4000-8000-000000000010'
for s in [worker,manager]:
    req(s,'PUT','/me/context',json={'spaceId':farm,'contextVersion':1})
    s.headers['X-Context-Version']='2'
assert req(admin,'GET','/platform/model-profiles') == [], "QA must use a fresh database"
assert req(admin,'GET','/platform/knowledge-bases') == [], "QA must use a fresh database"
profiles={}
for purpose,name,dims in [('CHAT','deepseek-ai/DeepSeek-V4.1-Flash',None),('EMBEDDING','Qwen/Qwen3-VL-Embedding-8B',4096),('RERANK','Qwen/Qwen3-VL-Reranker-8B',None)]:
    p=req(admin,'POST','/platform/model-profiles',json={'code':'QA_'+purpose,'title':'QA synthetic only '+purpose,'purpose':purpose,'endpointRef':'SILICONFLOW','modelName':name,'modelRevision':'2026-12-25','permittedScope':'PUBLIC','farmId':None,'dimensions':dims,'maxInputChars':24000,'timeoutSeconds':100})
    row=req(admin,'POST',f'/platform/model-profiles/{p}/probe',version=1)
    assert row['verifiedAt'], f'{purpose} probe failed'
    row=req(admin,'POST',f'/platform/model-profiles/{p}/enable',version=row['rowVersion'])
    assert row['enabled']
    profiles[purpose]=p
print('QA profiles verified',flush=True)
def publish_fixture(sourcekey,title,body,audience,query):
    base=req(admin,'POST','/platform/knowledge-bases',json={'code':sourcekey,'title':title,'audience':audience})
    f=req(admin,'POST','/platform/files?knowledge=true',files={'file':(sourcekey+'.txt',body.encode('utf-8'),'text/plain')})
    job=req(admin,'POST',f'/platform/knowledge-bases/{base}/revisions',expected=202,json={'fileId':f['id'],'sourceKey':sourcekey,'title':title})
    jobpath=f"/platform/index-jobs/{job['jobId']}"
    for _ in range(120):
        j=req(admin,'GET',jobpath)
        if j['state'] in ['SUCCEEDED','FAILED']:break
        time.sleep(1)
    assert j['state']=='SUCCEEDED',j.get('errorCode')
    r=j['revisionId'];source=j['sourceId']
    # Before review, no publication: attempt must hard-fail without model call.
    req(admin,'POST',f'/platform/sources/{source}/publish',expected=409,version=j['sourceVersion'],json={'revisionId':r,'reason':'QA negative control'})
    reviewers=req(admin,'GET',f'/platform/revisions/{r}/reviewers')
    reviewer=next(x for x in reviewers if x['login']=='demo_vet')
    assignment=req(admin,'POST',f'/platform/revisions/{r}/review-assignments',version=j['revisionVersion'],json={'reviewerId':reviewer['id'],'expiresAt':(datetime.datetime.now(datetime.timezone.utc)+datetime.timedelta(hours=2)).isoformat()})
    materials=req(vet,'GET',f'/review-assignments/{assignment}/materials')
    assert body[:20] in materials['markdown']
    req(vet,'POST',f'/review-assignments/{assignment}/decisions',version=materials['rowVersion'],json={'decision':'APPROVE','reason':'Synthetic protocol fixture. Not veterinary professional certification. Isolated QA only.','manifestDigest':materials['manifestDigest'],'reportDigest':materials['reportDigest']})
    j=req(admin,'GET',jobpath)
    probe=req(admin,'POST','/platform/retrieval-tests',version=j['revisionVersion'],json={'revisionId':r,'query':query,'expectedOrdinal':0,'embeddingProfileId':profiles['EMBEDDING']})
    assert probe['passed'],probe
    version=j['sourceVersion']
    req(admin,'POST',f'/platform/sources/{source}/publish',expected=202,version=version,json={'revisionId':r,'reason':'Synthetic QA fixture only','buildId':probe['buildId']})
    print('QA published synthetic',sourcekey,'build',probe['buildId'],flush=True)
    return probe['buildId']
build1=publish_fixture('QA_ALPHA','QA synthetic demonstration alpha','SYNTHETIC QA ONLY: archive token alpha-archive is BLUE-731. This is a fictional record, not farm data or medical advice.','ALL','alpha-archive')
build2=publish_fixture('QA_BETA','QA synthetic demonstration beta','SYNTHETIC QA ONLY: archive token beta-archive is RED-852. This is a fictional record, not farm data or medical advice.','VET','beta-archive')
path=f'/farms/{farm}'
avail=req(worker,'GET',path+'/model-profiles')
assert {p['id'] for p in avail} >= set(profiles.values())
search=req(worker,'POST',path+'/knowledge-search',json={'query':'alpha-archive','publicOnly':True,'embeddingProfileId':profiles['EMBEDDING'],'rerankProfileId':profiles['RERANK']})
print('search response',json.dumps(search,ensure_ascii=False)[:1400],flush=True)
assert 'BLUE-731' in json.dumps(search) and 'RED-852' not in json.dumps(search)
conv=req(worker,'POST',path+'/conversations',json={'title':'Isolated QA only','publicOnly':True})
def ask(question, use_models=True):
    body={'question':question,'chatProfileId':profiles['CHAT']}
    if use_models:body.update(embeddingProfileId=profiles['EMBEDDING'],rerankProfileId=profiles['RERANK'])
    run=req(worker,'POST',path+'/conversations/'+conv+'/answers',expected=202,json=body)
    end=path+'/answer-runs/'+run['runId']
    for _ in range(110):
        result=req(worker,'GET',end)
        if result['status'] not in ('QUEUED','RUNNING'):break
        time.sleep(1)
    print('answer',question,json.dumps(result,ensure_ascii=False)[:1800],flush=True)
    return run,result
run,positive=ask('In the synthetic QA record, what is the alpha-archive token? Cite the evidence.')
assert positive['status']=='COMPLETED' and 'BLUE-731' in positive['body'] and positive['citationKeys']=='K1' and positive['warnings']=='[]',positive
citation=req(worker,'GET',path+'/messages/'+run['messageId']+'/citations/K1')
assert 'BLUE-731' in citation['body'] and 'RED-852' not in citation['body']
req(manager,'GET',path+'/answer-runs/'+run['runId'],expected=404)
# Public-only profile cannot be used with private scope.
private=req(worker,'POST',path+'/conversations',json={'title':'Synthetic non-public scope deny','publicOnly':False})
req(worker,'POST',path+'/conversations/'+private+'/answers',expected=403,json={'question':'QA only','chatProfileId':profiles['CHAT']})
neg,negative=ask('qaNoMatchZ765423009966888',use_models=False)
assert negative['status']=='REFUSED' and negative['errorCode']=='INSUFFICIENT_EVIDENCE' and negative['body'] is None,negative
print('negative result status',negative['status'],'no model answer persisted; prior authorized citation may remain',flush=True)
print('QA_PASS positive citation, actual search, VET-only hidden, cross-user deny, private model deny',flush=True)
# Compare four actual retrieval channels over both authorized synthetic fixtures.
experiments='/platform/retrieval-experiments'
assert req(admin,'GET',experiments)==[]
labels=req(admin,'GET',experiments+'/labels')
queries=['alpha-archive','beta-archive']
selected=[{'query':q,'chunkId':next(x['id'] for x in labels if q in x['excerpt'])} for q in queries]
run_id=req(admin,'POST',experiments,json={'profileId':profiles['EMBEDDING'],
          'rerankProfileId':profiles['RERANK'],'synthetic':True,'labels':selected})
rows=req(admin,'GET',experiments+'/'+run_id)['report']['questions']
assert len(rows)==len(queries)
for method in ('BM25','VECTOR','RRF','RERANK'):
    recall=sum(q[method]['recallAt5'] for q in rows)/len(rows)
    mrr=sum(q[method]['reciprocalRank'] for q in rows)/len(rows)
    print(f'QA {method}: Recall@5={recall:.3f} MRR={mrr:.3f}',flush=True)
    assert recall==1.0,method
req(worker,'GET',experiments+'/labels',expected=403)
