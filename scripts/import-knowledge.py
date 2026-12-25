#!/usr/bin/env python3
"""Register checked corpus documents through the loopback platform API; never publishes."""
import argparse
import csv
import getpass
import hashlib
import json
import os
from pathlib import Path
import time
import uuid

import requests

ROOT = Path(__file__).resolve().parents[1]
CORPUS = ROOT / "docs" / "pig-health-knowledge"
API = "http://127.0.0.1:18080/api/v1"
NS = uuid.UUID("9979c1d7-4941-4ba0-ac2a-580a19516259")
BASES = {
    "PHK_REGULATIONS": "生猪健康法规资料（待专业复核）",
    "PHK_OPEN_PAPERS": "生猪健康开放论文（待专业复核）",
    "PHK_NC_RESEARCH": "生猪健康非商业研究资料（待专业复核）",
}
def idem(value):
    return str(uuid.uuid5(NS, value))

def manifest():
    def read(path):
        with path.open(encoding="utf-8-sig", newline="") as f:
            return list(csv.DictReader(f))
    candidates = read(CORPUS / "rag-review-list.csv")
    public = {r["id"]: r for r in read(CORPUS / "github-ready" / "PUBLIC-MANIFEST.csv")}
    accepted, held = [], []
    for row in candidates:
        license_row = public.get(row["id"])
        if not license_row or license_row["rag_status"] not in {
            "review_candidate", "noncommercial_review_candidate"
        }:
            held.append({"id": row["id"], "reason": "未核实可再分发/处理许可"})
            continue
        if row["review_required"] != "True" or row["publish_ready"] != "False":
            raise ValueError(f"Unexpected candidate review state: {row['id']}")
        path = (CORPUS / row["path"]).resolve()
        if not path.is_relative_to(CORPUS.resolve() / "rag-candidates"):
            raise ValueError(f"Out-of-scope candidate path: {row['id']}")
        if path.suffix.lower() not in (".pdf", ".md", ".txt") or not 0 < path.stat().st_size <= 8 * 1024 * 1024:
            raise ValueError(f"Unsupported candidate or size: {row['id']}")
        original = (CORPUS / "github-ready" / license_row["public_path"]).resolve()
        if not original.is_relative_to(CORPUS.resolve() / "github-ready"):
            raise ValueError(f"Out-of-scope public path: {row['id']}")
        if hashlib.sha256(original.read_bytes()).hexdigest() != license_row["sha256"]:
            raise ValueError(f"Public attachment digest mismatch: {row['id']}")
        digest = hashlib.sha256(path.read_bytes()).hexdigest()
        if digest != row["candidate_sha256"]:
            raise ValueError(f"Digest mismatch: {row['id']}")
        base = ("PHK_NC_RESEARCH" if license_row["rag_status"] == "noncommercial_review_candidate"
                else "PHK_REGULATIONS" if license_row["type"] != "paper" else "PHK_OPEN_PAPERS")
        accepted.append((row, path, digest, base, license_row))
    if len({r[0]["id"] for r in accepted}) != len(accepted):
        raise ValueError("Duplicate source keys")
    return accepted, held

def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("--dry-run", action="store_true")
    p.add_argument("--login", default="demo_admin")
    p.add_argument("--in-flight", type=int, default=6, choices=range(1, 9))
    p.add_argument("--limit", type=int, default=None)
    p.add_argument("--report", type=Path, default=Path.home() / "muzhi-rag-backups" / "import-report.json")
    args = p.parse_args()
    if args.limit is not None and args.limit < 1:
        p.error("--limit must be positive")
    accepted, held = manifest()
    selected = accepted[:args.limit]
    print(f"eligible={len(accepted)} held={len(held)} selected={len(selected)}", flush=True)
    if args.dry_run:
        return 0
    password = os.environ.get("PIGHEALTH_IMPORT_PASSWORD") or getpass.getpass("Platform admin password: ")
    session = requests.Session()
    session.trust_env = False
    def req(method, path, *, key=None, timeout=60, **kwargs):
        h = {"Idempotency-Key": idem(key)} if key else {}
        r = session.request(method, API + path, headers=h, timeout=timeout,
                            allow_redirects=False, **kwargs)
        if not r.ok:
            raise RuntimeError(f"{method} {path}: HTTP {r.status_code}")
        return r.json()
    credentials = req("POST", "/auth/sessions", json={
        "login": args.login, "password": password, "deviceKey": "local-corpus-import"
    })
    del password
    session.headers["Authorization"] = "Bearer " + credentials["accessToken"]
    user = req("GET", "/me")["user"]
    if not user["admin"] or user["spaceId"] is not None:
        raise RuntimeError("Platform administrator context required")
    session.headers["X-Context-Version"] = str(user["contextVersion"])
    prefixes = "/platform/knowledge-bases"
    bases = {x["code"]: x["id"] for x in req("GET", prefixes)}
    for base, title in BASES.items():
        if base not in bases and any(x[3] == base for x in selected):
            bases[base] = req("POST", prefixes, key="base:" + base, json={
                "code": base, "title": title, "audience": "VET"
            })
    active = {b: prefixes + "/" + id + "/revisions" for b,id in bases.items() if b in BASES}
    all_results = []
    args.report.parent.mkdir(parents=True, exist_ok=True)
    def persist():
        temp = args.report.with_suffix(args.report.suffix + ".tmp")
        temp.write_text(json.dumps({"eligible":len(accepted), "held": held, "sources": all_results},
                                   ensure_ascii=False, indent=2), encoding="utf-8")
        temp.replace(args.report)
    def snapshot():
        return {(base, row["sourceKey"]):row for base,path in active.items() for row in req("GET", path)}
    current = snapshot()
    def update():
        for result in all_results:
            newer = current.get((result["base"],result["id"]))
            if newer:
                result.update({k:newer.get(k) for k in
                               ("jobId","revisionId","state","status","errorCode","digest")})
        persist()
    for row, path, digest, base, license_row in selected:
        current = snapshot()
        existing = current.get((base, row["id"]))
        if existing and existing["digest"] != digest:
            raise RuntimeError(f"Refusing to overwrite changed source {row['id']}")
        while not existing and sum(v["state"] in ("QUEUED","RUNNING") for v in current.values()) >= args.in_flight:
            time.sleep(2)
            current = snapshot()
            update()
        if not existing:
            with path.open("rb") as f:
                file = req("POST", "/platform/files?knowledge=true", key=f"file:{row['id']}:{digest}",
                           files={"file": (path.name, f, "application/pdf" if path.suffix.lower()==".pdf" else "text/plain")})
            if file["digest"] != digest:
                raise RuntimeError(f"Uploaded digest mismatch: {row['id']}")
            title = (f"[{row['id']}] {row.get('year','')} {row['title']}").strip()[:160]
            req("POST", active[base], key=f"revision:{row['id']}:{digest}",
                json={"fileId":file["id"],"sourceKey":row["id"],"title":title})
            current = snapshot()
            existing = current.get((base,row["id"]))
        if not existing:
            raise RuntimeError(f"Registration not visible: {row['id']}")
        result = {"id":row["id"],"base":base,"sha256":digest,"source":license_row["source"],
                  "rights":license_row["rights"],"manifestPath":row["path"],
                  "publicPath":license_row["public_path"],"doi":license_row["doi"],
                  "authors":license_row["authors"],"year":license_row["year"]}
        all_results.append(result)
        update()
        print(f"{len(all_results)}/{len(selected)} {row['id']} {result['state']} {result['status']}", flush=True)
    deadline = time.monotonic() + 900
    while any(r["state"] in ("QUEUED","RUNNING") for r in all_results):
        if time.monotonic() >= deadline:
            print("Remaining jobs still processing; rerun safely to refresh.", flush=True)
            break
        time.sleep(3)
        current = snapshot()
        update()
    counts = {}
    for row in all_results:
        key = f"{row['state']}/{row['status']}"
        counts[key] = counts.get(key, 0) + 1
    print(json.dumps(counts, ensure_ascii=False), flush=True)
    return 0 if all(r["state"] == "SUCCEEDED" for r in all_results) else 2

if __name__ == "__main__":
    raise SystemExit(main())
