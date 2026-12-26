import io
import os
import sys
import uuid
from types import SimpleNamespace
from unittest import TestCase, main, mock

import qa_performance as perf


class PerformanceTests(TestCase):
    @mock.patch("qa_performance.psycopg2.connect")
    def test_reject_existing_databases_before_connecting(self, connect):
        for name in ("pighealth", "muzhi_qa_demo_main", "muzhi_qa_demo_perf", "muzhi_qa_demo_perf/a"):
            with self.subTest(name=name), mock.patch.dict(os.environ, PIGHEALTH_QA_WRITE=name):
                with self.assertRaises(ValueError):
                    perf.database(SimpleNamespace(pg=36479))
        connect.assert_not_called()

    @mock.patch("qa_performance.database")
    @mock.patch.dict(os.environ, PIGHEALTH_QA_WRITE="muzhi_qa_demo_perfsmoke")
    def test_reject_shared_ports_and_writes_outside_dedicated_clone(self, database):
        for flags in (["--pg", "15432"], ["--api", "18080"], ["--web", "70000"],
                      ["--mixed", "--repeat", "1"], ["--mixed", "--backlog"]):
            with mock.patch.object(sys, "argv", ["perf", "--output", "unused", *flags]), \
                    mock.patch("sys.stderr", io.StringIO()), self.assertRaises(SystemExit):
                perf.main()
        database.assert_not_called()

    @mock.patch("qa_performance.psycopg2.connect")
    @mock.patch.dict(os.environ, PIGHEALTH_QA_WRITE="muzhi_qa_demo_perftest", DB_PASSWORD="unused")
    def test_refuse_binding_wrong_version_or_missing_client(self, connect):
        db = connect.return_value
        cursor = db.cursor.return_value.__enter__.return_value
        for row in ((1, 1, 96, 1, 10, "on"), (0, 1, 95, 1, 10, "on"),
                    (0, 1, 96, 0, 10, "on"), (0, 1, 96, 1, 10, "off")):
            cursor.fetchone.return_value = row
            with self.assertRaises(RuntimeError):
                perf.database(SimpleNamespace(pg=36479))
        db.set_session.assert_called_with(readonly=True, autocommit=True)

    def test_api_must_match_observed_database(self):
        db = mock.MagicMock()
        db.cursor.return_value.__enter__.return_value.fetchone.return_value = (0,)
        with self.assertRaises(RuntimeError):
            perf.confirm_session(db, "demo_worker", str(uuid.uuid4()))

    @mock.patch("qa_performance.request")
    def test_writes_use_distinct_visible_items(self, request):
        table = {("worker", "news"): ({}, "/notifications?limit=15")}
        page = {"items": [{"id": str(uuid.uuid4())} for _ in range(12)]}
        request.return_value = SimpleNamespace(status=200), page
        args = SimpleNamespace(api=38098)
        jobs, ids = perf.mixed_jobs(args, table)
        self.assertEqual(len(jobs), 84)
        self.assertEqual([table[j][1] for j in jobs if j[1].startswith("read_")],
                         ["/notifications/" + ident + "/read" for ident in ids])
        page["items"][1] = page["items"][0]
        with self.assertRaises(RuntimeError):
            perf.mixed_jobs(args, table)

    def test_nearest_rank_includes_errors_and_reports_four_roles(self):
        rows = [("todo", i, 200) for i in range(1, 20)] + [("todo", 30000, "TimeoutError")]
        self.assertEqual(perf.stats(rows), dict(requests=20, p50=10, p95=19, p99=30000,
                                               errors={"TimeoutError": 1}))
        self.assertEqual(set(who for who, _ in perf.MIX), set(perf.ROLES))
        self.assertEqual(18, len(perf.MIX))

    def test_delta_uses_only_the_observation_window(self):
        before = {1: (10, 3, 42, 9.1, 2, "todo")}
        after = {1: (11, 4, 46, 10.2, 2, "todo"), 2: (2, 1, 3, 7, 0, "todo")}
        self.assertEqual(perf.deltas(before, after)["todo"],
                         dict(calls=3, plans=2, plan_ms=7, exec_ms=8.1, jit_ms=0))


if __name__ == "__main__":
    main()
