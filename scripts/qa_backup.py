"""Local QA database snapshots and freshness checks. No production or remote targets."""
import argparse
import datetime as dt
import hashlib
import http.client
import json
import os
from pathlib import Path
import re
import subprocess
import sys
import tempfile
import time
import uuid

CONTAINER = 'pighealth-v2-postgres-1'


def directory(database):
    if not re.fullmatch(r'muzhi_qa_[a-z0-9_]+', database):
        raise ValueError('INVALID_TARGET')
    base = Path(os.getenv('LOCALAPPDATA') or Path.home()) / 'Muzhi' / 'qa-backups'
    location = (base / database).resolve()
    if location.parent != base.resolve() or location.name != database:
        raise ValueError('INVALID_LOCATION')
    return location


def digest(path):
    with path.open('rb') as stream:
        return hashlib.file_digest(stream, 'sha256').hexdigest()


def snapshot(database):
    root = directory(database)
    root.mkdir(mode=0o700, parents=True, exist_ok=True)
    name = dt.datetime.now(dt.timezone.utc).strftime('%Y%m%dT%H%M%S%fZ') + '-' + uuid.uuid4().hex
    with tempfile.TemporaryDirectory(dir=root) as tmp:
        stage = Path(tmp)
        data = stage / 'snapshot.dump'
        with data.open('xb') as stream:
            subprocess.run(['docker', 'exec', CONTAINER, 'pg_dump', '-U', 'pighealth',
                            '-Fc', '--no-owner', '--no-acl', database],
                           check=True, timeout=600, stdout=stream, stderr=subprocess.DEVNULL)
        with data.open('rb') as stream:
            subprocess.run(['docker', 'exec', '-i', CONTAINER, 'pg_restore', '--list'],
                           check=True, timeout=120, stdin=stream, stdout=subprocess.DEVNULL,
                           stderr=subprocess.DEVNULL)
        (stage / 'digest').write_text(digest(data), encoding='ascii')
        stage.rename(root / name)


def check(database, hours):
    root = directory(database)
    if not root.is_dir():
        return 'MISSING'
    batches = sorted(p for p in root.iterdir()
                     if re.fullmatch(r'[0-9]{8}T[0-9]{12}Z-[a-f0-9]{32}', p.name))
    if not batches:
        return 'MISSING'
    batch = batches[-1]
    data = batch / 'snapshot.dump'
    stamp = batch / 'digest'
    if batch.resolve().parent != root or any(
            p.is_symlink() or not p.is_file() for p in (data, stamp)):
        return 'INCOMPLETE'
    if stamp.stat().st_size != 64 or digest(data) != stamp.read_text(encoding='ascii'):
        return 'DIGEST_MISMATCH'
    age = time.time() - data.stat().st_mtime
    if age < -60 or age > hours * 3600:
        return 'STALE'
    return 'OK'


def probe():
    connection = http.client.HTTPConnection('127.0.0.1', 18080, timeout=3)
    try:
        connection.request('GET', '/api/health')
        reply = connection.getresponse()
        if reply.status != 200:
            return 'HTTP_ERROR'
        data = reply.read(1025)
        if len(data) <= 1024 and json.loads(data) == {'status': 'UP', 'service': 'pighealth'}:
            return 'OK'
        return 'UNEXPECTED_RESPONSE'
    except (OSError, ValueError, http.client.HTTPException):
        return 'PROBE_FAILED'
    finally:
        connection.close()


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('command', choices=['create', 'check', 'monitor'])
    parser.add_argument('--database', required=True)
    parser.add_argument('--hours', type=int, default=24)
    args = parser.parse_args()
    if not 1 <= args.hours <= 8760:
        parser.error('hours must be 1..8760')
    try:
        if args.command == 'create':
            snapshot(args.database)
        status = check(args.database, args.hours)
    except (ValueError, OSError, subprocess.SubprocessError):
        status = 'CHECK_FAILED'
    if args.command == 'monitor':
        health = probe()
        print(json.dumps({'component': 'local_http', 'status': health,
                          'at': dt.datetime.now(dt.timezone.utc).isoformat()}))
    else:
        health = 'OK'
    print(json.dumps({'component': 'qa_database_backup', 'status': status,
                      'at': dt.datetime.now(dt.timezone.utc).isoformat()}))
    return 0 if status == health == 'OK' else 1


if __name__ == '__main__':
    sys.exit(main())
