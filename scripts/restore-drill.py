"""Offline local QA restore rehearsal. Requires Docker and boto3. Never writes to source."""
import argparse
import hashlib
import json
import os
import re
import secrets
import subprocess
import sys
import time
from contextlib import closing, contextmanager

import boto3
from botocore.config import Config


def require(condition, message):
    if not condition:
        raise RuntimeError(message)


def docker(*args, data=None, env=None):
    return subprocess.run(
        ["docker", *args], input=data, capture_output=True,
        check=True, timeout=180, env=env,
    ).stdout


def query(container, db, sql):
    # The aggregate query can exceed the Windows process command-line limit.
    return docker("exec", "-i", container, "psql", "-XAt", "-v", "ON_ERROR_STOP=1",
                  "-U", "pighealth", "-d", db, data=sql.encode("utf-8")).decode().splitlines()


@contextmanager
def isolated_postgres(image):
    environment = dict(os.environ, POSTGRES_PASSWORD=secrets.token_urlsafe(32))
    container = docker(
        "run", "--rm", "-d", "--network", "none", "--pull=never",
        "-e", "POSTGRES_USER=pighealth", "-e", "POSTGRES_PASSWORD",
        "--tmpfs", "/var/lib/postgresql/data:rw,size=512m", image, env=environment,
    ).decode().strip()
    require(re.fullmatch("[0-9a-f]{64}", container), "未取得演练容器编号")
    try:
        for _ in range(60):
            try:
                docker("exec", container, "pg_isready", "-h", "127.0.0.1", "-U", "pighealth")
                break
            except subprocess.CalledProcessError:
                time.sleep(1)
        else:
            raise RuntimeError("临时数据库未就绪")
        yield container
    finally:
        docker("stop", container)


def fingerprint(container, db):
    # Only aggregate digests leave PostgreSQL. Compare order-independent row multisets.
    tables = query(container, db, "select tablename from pg_tables where schemaname='public' order by 1")
    require({"flyway_schema_history", "clinical_case", "health_file"}.issubset(tables),
            "未找到完整业务表")
    require(all(re.fullmatch("[a-z0-9_]+", name) for name in tables), "表名异常")
    statements = [
        f"""select '{name}',count(*),encode(sha256(convert_to(
            coalesce(string_agg(digest,'' order by digest),''),'UTF8')),'hex')
            from (select encode(sha256(convert_to(to_jsonb(t)::text,'UTF8')),'hex') digest
            from public."{name}" t) records"""
        for name in tables
    ]
    rows = query(container, db, "set time zone 'UTC'; " + " union all ".join(statements))
    return sorted(row for row in rows if "|" in row)


def check_objects(client, container, target):
    rows = query(container, "pighealth", """
        select json_build_array('photo','incidents/'||farm_id||'/'||id,digest,size_bytes)
        from health_file union all
        select json_build_array('document',coalesce(farm_id::text,'public')||'/original/'||id,digest,size_bytes)
        from knowledge_file union all
        select json_build_array('export','exports/'||id,digest,size_bytes) from export_object where published
    """)
    counts = {"photo": 0, "document": 0, "export": 0, "sourceVersioned": 0, "rolledBack": 0}
    written = []

    def put(key, content, media):
        result = client.put_object(Bucket=target, Key=key, Body=content, ContentType=media)
        version = result["VersionId"]
        written.append((key, version))
        return version

    client.create_bucket(Bucket=target)
    try:
        client.put_bucket_versioning(Bucket=target, VersioningConfiguration={"Status": "Enabled"})
        for line in rows:
            kind, key, digest, size = json.loads(line)
            source = (os.getenv("KNOWLEDGE_BUCKET", "muzhi-knowledge")
                      if kind == "document" else os.environ["MINIO_BUCKET"])
            meta = client.head_object(Bucket=source, Key=key)
            require(meta["ContentLength"] == size, "源对象长度与数据库不符")
            version = meta.get("VersionId")
            selector = {"VersionId": version} if version else {"IfMatch": meta["ETag"]}
            obj = client.get_object(Bucket=source, Key=key, **selector)
            with closing(obj["Body"]) as stream:
                content = stream.read()
            require(len(content) == size and hashlib.sha256(content).hexdigest() == digest,
                    "源对象长度或摘要不符")
            pinned = put(key, content, obj["ContentType"])
            if counts[kind] == 0:
                # Simulate an accidental overwrite only inside the temporary bucket.
                later = put(key, b"synthetic overwrite", "text/plain")
                require(later != pinned, "未生成独立版本")
                previous = client.get_object(Bucket=target, Key=key, VersionId=pinned)
                with closing(previous["Body"]) as stream:
                    put(key, stream.read(), previous["ContentType"])
                counts["rolledBack"] += 1
            copy = client.get_object(Bucket=target, Key=key)
            with closing(copy["Body"]) as stream:
                require(stream.read() == content and copy["ContentType"] == obj["ContentType"],
                        "还原对象不一致")
            counts[kind] += 1
            counts["sourceVersioned"] += int(bool(version and version != "null"))
        for kind in ("photo", "document", "export"):
            require(counts[kind] > 0, "缺少恢复样本 " + kind + "，请重新运行联测")
        return counts
    finally:
        for key, version in reversed(written):
            client.delete_object(Bucket=target, Key=key, VersionId=version)
        client.delete_bucket(Bucket=target)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--container", default="pighealth-v2-postgres-1")
    parser.add_argument("--database", required=True)
    args = parser.parse_args()
    require(re.fullmatch("muzhi_qa_race_[a-z0-9_]+", args.database), "仅允许专用联测库")
    require(re.fullmatch("[a-zA-Z0-9][a-zA-Z0-9_.-]*", args.container), "容器名异常")
    endpoint = os.environ["MINIO_ENDPOINT"]
    require(re.fullmatch(r"http://(localhost|127\.0\.0\.1):[0-9]+/?", endpoint), "仅允许本机 MinIO")
    client = boto3.client("s3", endpoint_url=endpoint, region_name="us-east-1",
                          aws_access_key_id=os.environ["MINIO_USER"],
                          aws_secret_access_key=os.environ["MINIO_PASSWORD"],
                          config=Config(proxies={}, s3={"addressing_style": "path"}))
    source = args.container
    image = docker("inspect", "--format", "{{.Image}}", source).decode().strip()
    require(re.fullmatch("sha256:[0-9a-f]{64}", image), "数据库镜像无效")
    expected = fingerprint(source, args.database)
    dump = docker("exec", source, "pg_dump", "-U", "pighealth", "-Fc", args.database)
    with isolated_postgres(image) as target:
        docker("exec", "-i", target, "pg_restore", "-U", "pighealth", "-d", "pighealth",
               "--no-owner", "--no-acl", "--single-transaction", data=dump)
        actual = fingerprint(target, "pighealth")
        if expected != actual:
            differences = {line.split("|")[0] for line in set(expected) ^ set(actual)}
            raise RuntimeError("数据变化或还原不完整 " + ",".join(sorted(differences)))
        counts = check_objects(client, target, "muzhi-drill-" + secrets.token_hex(10))
        require(expected == fingerprint(source, args.database), "源库有并发写入，请停写后复测")
    print(json.dumps({"tables": len(actual), **counts}))


if __name__ == "__main__":
    try:
        main()
    except Exception as exc:
        # Avoid echoing SQL, object keys, credentials or business rows.
        print("恢复演练失败", str(exc) if type(exc) is RuntimeError else type(exc).__name__,
              file=sys.stderr)
        sys.exit(1)
