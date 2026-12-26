import io
import os
import sys
from collections import Counter
from unittest import TestCase, main, mock

import qa_perf64 as bench


class IndependentSessionTests(TestCase):
    def test_one_manager_eight_vets_fifty_five_workers(self):
        users = bench.actors()
        self.assertEqual(len(set(users)), 64)
        self.assertEqual(users[0], "demo_manager")
        self.assertEqual(users[1:9], [f"perf64_0{i}" for i in range(2, 10)])
        self.assertEqual(users[9:], [f"perf64_{i}" for i in range(10, 65)])

    def test_actions_are_independent_and_versioned(self):
        orders = set()
        for i in range(64):
            jobs = [(f"work{i}-{n}", f"note{i}-{n}", 9) for n in range(2)]
            for n in range(2):
                group = [bench.operation(i, 4*n+k, jobs) for k in range(4)]
                names = [row[0] for row in group]
                if i == 0:
                    self.assertTrue(all(row[2] == "GET" for row in group))
                    continue
                orders.add(tuple(names))
                self.assertEqual(Counter(names), Counter(["dashboard", "todo", "read", "complete"]))
                self.assertLess(names.index("read"), names.index("complete"))
                done = group[names.index("complete")]
                self.assertEqual(done[1], f"/work-items/work{i}-{n}/complete")
                self.assertEqual(done[3], {"If-Match": '"9"'})
                self.assertEqual(group[names.index("read")][1], f"/notifications/note{i}-{n}/read")
        self.assertEqual(len(orders), 4)

    @mock.patch("qa_perf64.database")
    def test_limit_ports_fixture_and_duration_before_login(self, database):
        for name, flags in [("pighealth", []), ("muzhi_qa_demo_perf64seed", []),
                            ("muzhi_qa_demo_perf64base", ["--pg", "15432"]),
                            ("muzhi_qa_demo_perf64final", ["--api", "18080"]),
                            ("muzhi_qa_demo_perf64base", ["--seconds", "0"]),
                            ("muzhi_qa_demo_perf64pilot2", ["--rounds", "321"])]:
            with self.subTest(name=name, flags=flags), mock.patch.dict(os.environ, PIGHEALTH_QA_WRITE=name), \
                    mock.patch.object(sys, "argv", ["bench", "--output", "unused", *flags]), \
                    mock.patch("sys.stderr", io.StringIO()), self.assertRaises(SystemExit):
                bench.main()
        database.assert_not_called()

    def test_reject_reused_sessions_bindings_or_incomplete_assignments(self):
        database = mock.MagicMock()
        cursor = database.cursor.return_value.__enter__.return_value
        name = "muzhi_qa_demo_perf64base"
        for row in [(name, 68, 1, 0, 1), (name, 68, 0, 1, 1), (name, 68, 0, 0, 2),
                    ("other", 68, 0, 0, 1), (name, 68, 0, 0, 1)]:
            cursor.fetchone.return_value = row
            with mock.patch.dict(os.environ, PIGHEALTH_QA_WRITE=name), self.assertRaises(ValueError):
                bench.prepare(database)

    def test_wrong_response_does_not_count_as_success(self):
        self.assertFalse(bench.valid("complete", "another", "mine"))
        self.assertFalse(bench.valid("read", {}, "mine"))
        self.assertFalse(bench.valid("dashboard", {"tasks": {"items": []}}, None))
        self.assertTrue(bench.valid("complete", "mine", "mine"))
        self.assertTrue(bench.valid("read", None, "mine"))

    def test_statistics_are_scoped_to_the_actual_run(self):
        before = {"pending": (4, 1.1, 2.1), "static": (1, 1, 1)}
        after = {"pending": (7, 2.7, 3.4), "static": (1, 1, 1)}
        self.assertEqual(bench.sql_diff(before, after),
                         {"pending": {"calls": 3, "plan_ms": 1.6, "exec_ms": 1.3}})
        summary = bench.summarize([("read", 4, 200, 1), ("complete", 17, 412, 2)])
        self.assertEqual(summary["errors"], {412: 1})
        self.assertEqual(summary["endpoints"]["complete"]["p95"], 17)


if __name__ == "__main__":
    main()
