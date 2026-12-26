import io
import os
import sys
from unittest import TestCase, main, mock

import qa_contention as hot


class ContentionTests(TestCase):
    def test_only_fresh_dedicated_clones_on_local_test_ports(self):
        allowed = "muzhi_qa_demo_perfhotfinal3"
        for db, args in [("pighealth", []), ("muzhi_qa_demo_perfhotseed", []),
                         ("muzhi_qa_demo_perf64base", []), (allowed, ["--api", "8080"]),
                         (allowed, ["--web", "5173"]), (allowed, ["--pg", "15432"])]:
            with self.subTest(db=db, args=args), mock.patch.dict(os.environ, PIGHEALTH_QA_WRITE=db), \
                    mock.patch.object(sys, "argv", ["test", "--output", "result.json", *args]), \
                    mock.patch.object(sys, "stderr", io.StringIO()), mock.patch.object(hot, "database") as connect:
                with self.assertRaises(SystemExit):
                    hot.main()
                connect.assert_not_called()

    def test_wrong_roster_binding_or_session_prevents_login(self):
        name = "muzhi_qa_demo_perfhotbase"
        expected = [name, 69, 0, 0, 64, 1]
        with mock.patch.dict(os.environ, PIGHEALTH_QA_WRITE=name), mock.patch.object(hot, "one") as one:
            one.return_value = tuple(expected)
            hot.fixture(None)
            for i, value in enumerate(["pighealth", 70, 1, 1, 63, 2]):
                changed = expected.copy()
                changed[i] = value
                one.return_value = tuple(changed)
                with self.assertRaises(RuntimeError):
                    hot.fixture(None)

    def test_shared_key_collides_only_within_the_same_wave(self):
        farm = mock.Mock()
        for shared in [False, True]:
            farm.shared_key = shared
            first, second = [hot.TestFarm.contenders(farm, "/claim") for _ in range(2)]
            self.assertEqual(len({c.user for c in first}), 64)
            self.assertEqual(len({c.key for c in first}), 1 if shared else 64)
            self.assertTrue({c.key for c in first}.isdisjoint(c.key for c in second))

    def test_every_winner_position_and_expected_conflict_are_accepted(self):
        self.assertEqual(64, len(set(hot.VETS)))
        commands = [hot.Command(vet, "/claim") for vet in hot.VETS]
        self.assertEqual(64, len({c.key for c in commands}))
        for i in range(64):
            rows = [hot.Reply(cmd, 412, {"code": "TRIAGE_CLAIMED"}, str(j), 1) for j, cmd in enumerate(commands)]
            rows[i] = hot.Reply(commands[i], 200, "record", str(i), 1)
            hot.outcomes(rows, [{200: 1, "TRIAGE_CLAIMED": 63}])
            for status in (200, 409, 500):
                rows[(i+1) % 64].status = status
                with self.assertRaises(RuntimeError):
                    hot.outcomes(rows, [{200: 1, "TRIAGE_CLAIMED": 63}])

    def test_replay_needs_one_receipt_and_no_second_success_or_change(self):
        cmd = hot.Command(hot.VETS[0], "/complete")
        replies = [hot.Reply(cmd, 200, "task", str(i), 1) for i in range(64)]
        receipt = (cmd.user, cmd.key, "task")
        event = ("0", cmd.user, "SUCCESS", None, "task", "POST /api/v1/complete")
        farm = mock.Mock()
        with mock.patch.object(hot, "query", side_effect=[[], [], [receipt]]):
            self.assertEqual(hot.TestFarm.audits(farm, replies, 0), (0, 0))
        for results in [([event], [], [receipt]), ([], [("3",)], [receipt]),
                        ([], [], []), ([], [], [receipt, receipt])]:
            with mock.patch.object(hot, "query", side_effect=results), self.assertRaises(RuntimeError):
                hot.TestFarm.audits(farm, replies, 0)

    def test_each_denied_request_requires_the_right_actor_and_reason(self):
        cmd = hot.Command(hot.VETS[1], "/complete")
        denied = [hot.Reply(cmd, 404, {"code": "NOT_FOUND"}, "trace", 1)]
        event = ["trace", cmd.user, "DENIED", "NOT_FOUND", None, "POST"]
        with mock.patch.object(hot, "query", side_effect=[[event], [], []]):
            self.assertEqual(hot.TestFarm.audits(mock.Mock(), denied, 0), (0, 1))
        for i, value in [(1, hot.OWNER), (2, "FAILED"), (3, "KEY_REUSED")]:
            changed = event.copy()
            changed[i] = value
            with mock.patch.object(hot, "query", return_value=[changed]), self.assertRaises(RuntimeError):
                hot.TestFarm.audits(mock.Mock(), denied, 0)


if __name__ == "__main__":
    main()
