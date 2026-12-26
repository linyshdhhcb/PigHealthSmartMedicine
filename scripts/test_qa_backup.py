import os
import tempfile
from unittest import TestCase, mock, main

import qa_backup as backups


class BackupTests(TestCase):
    @mock.patch('qa_backup.http.client.HTTPConnection')
    def test_health_rejects_redirects_and_unknown_services(self, connect):
        client = connect.return_value
        response = client.getresponse.return_value
        response.status = 200
        response.read.return_value = b'{"service":"pighealth","status":"UP"}'
        self.assertEqual(backups.probe(), 'OK')
        response.read.return_value = b'{"status":"UP","service":"other"}'
        self.assertEqual(backups.probe(), 'UNEXPECTED_RESPONSE')
        response.status = 302
        self.assertEqual(backups.probe(), 'HTTP_ERROR')
        client.request.side_effect = TimeoutError()
        self.assertEqual(backups.probe(), 'PROBE_FAILED')
        self.assertEqual(client.close.call_count, 4)

    def test_only_local_qa(self):
        for name in ['pighealth', '../other', 'muzhi_qa_x/y', 'muzhi_qa_']:
            with self.assertRaises(ValueError):
                backups.directory(name)

    def test_missing_damaged_and_stale(self):
        with tempfile.TemporaryDirectory() as tmp, mock.patch.dict(os.environ, {'LOCALAPPDATA': tmp}):
            db = 'muzhi_qa_sample'
            self.assertEqual(backups.check(db, 24), 'MISSING')
            root = backups.directory(db) / ('20261226T010101000000Z-' + 'a'*32)
            root.mkdir(parents=True)
            self.assertEqual(backups.check(db, 24), 'INCOMPLETE')
            dump = root / 'snapshot.dump'
            dump.write_bytes(b'fixture')
            (root / 'digest').write_text(backups.digest(dump))
            self.assertEqual(backups.check(db, 24), 'OK')
            os.utime(dump, (1, 1))
            self.assertEqual(backups.check(db, 24), 'STALE')
            dump.write_bytes(b'changed')
            self.assertEqual(backups.check(db, 24), 'DIGEST_MISMATCH')


if __name__ == '__main__':
    main()
