import io
import os
import sys
from types import SimpleNamespace
from unittest import TestCase, main, mock

import qa_queue as queue


class QueueTests(TestCase):
    def test_each_approval_gets_a_different_target_and_the_actual_manager(self):
        for n in range(1, 11):
            rotations = list(queue.rotations(n))
            previous = queue.OWNER
            seen = set()
            for i, (outgoing, incoming, mixed) in enumerate(rotations):
                self.assertEqual(outgoing, previous)
                self.assertIn(incoming, queue.VETS)
                self.assertNotIn(incoming, seen)
                self.assertEqual(mixed, i % 2 == 0)
                previous = incoming
                seen.add(incoming)
            self.assertEqual(len(seen), 2*n)

    def test_approvals_must_match_the_authenticated_admin_and_distinct_users(self):
        for mixed, shared in [(True, False), (True, True), (False, False)]:
            farm = mock.Mock(shared_key=shared)
            farm.expect.return_value = "proposal"
            farm.wave.side_effect = lambda _, cmds, *a, **kw: [SimpleNamespace(command=c, body="proposal")
                                                               for c in cmds if c.user == queue.ADMIN]
            target = queue.VETS[-1]
            notices = [(kind, "DONE", event, name)
                       for kind, name in [("HANDOVER", target), ("REVIEW", queue.ADMIN)]
                       for event in ["ASSIGNED", "DONE"]]
            with mock.patch.object(queue, "one", return_value=(target, "CONFIRMED", 3)), \
                    mock.patch.object(queue, "query", return_value=notices):
                queue.QueueFarm.approve(farm, queue.OWNER, target, mixed)
            first = farm.wave.call_args_list[0].args[1]
            self.assertEqual(len(first), 64)
            self.assertEqual(len({cmd.user for cmd in first}), 64 if mixed else 1)
            self.assertEqual(len({cmd.key for cmd in first}), 64 if mixed and not shared else 1)
            self.assertEqual(sum(cmd.user == queue.ADMIN for cmd in first), 1 if mixed else 64)
            if not mixed:
                self.assertEqual(farm.wave.call_args.args[1], first)
                self.assertEqual(farm.wave.call_args.kwargs, {"commits": 0})

    def test_no_connections_to_non_test_clones_or_normal_ports(self):
        for db, port in [("pighealth", "38098"), ("muzhi_qa_demo_perfhotseed", "38098"),
                         ("muzhi_qa_demo_perfhotbase2", "8080"), ("muzhi_qa_demo_perfhotpilot", "65536")]:
            argv = ["test", "--api", port, "--output", "result.json"]
            with mock.patch.dict(os.environ, PIGHEALTH_QA_WRITE=db), mock.patch.object(sys, "argv", argv), \
                    mock.patch.object(sys, "stderr", io.StringIO()), mock.patch.object(queue, "database") as connect:
                with self.assertRaises(SystemExit):
                    queue.main()
                connect.assert_not_called()


if __name__ == "__main__":
    main()
