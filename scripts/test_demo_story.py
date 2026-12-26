"""Run against a fresh, isolated demo database with the four demo identities."""
import argparse
import unittest
from seed_demo_story import Story, require

BASELINE = """
with batches as (
    select id from herd_batch where farm_id='a2740000-0000-4000-8000-000000000010'
    and code in ('MZ-DEMO-01','MZ-DEMO-02','MZ-DEMO-03')
), reports as (
    select * from incident where batch_id in (select id from batches)
), cases as (
    select c.*,r.closed_at from clinical_case c join case_round r on r.id=c.current_round_id
    join case_incident s on s.case_id=c.id where s.incident_id in (select id from reports)
), tasks as (
    select t.* from execution_task t join care_plan p on t.plan_id=p.id
    join cases c on c.id=p.case_id where p.signed_at is not null
)
select (select sum(resulting_count) from batch_location where to_at is null and batch_id in (select id from batches)),
    (select count(*) from reports),
    (select count(*) from reports i join inspection_record r on r.id=i.record_id where r.outcome='ABNORMAL'),
    (select count(*) from cases),
    (select count(*) from cases where closed_at is not null),
    (select count(*) from tasks where status='PENDING'),
    (select count(*) from tasks where status='DONE'),
    (select count(*) from prevention_target t join prevention_plan p on t.plan_id=p.id
        where p.batch_id in (select id from batches) and t.status in ('HOLD','READY','ASSIGNED')),
    (select count(distinct w.id) from work_item w join notification n on n.work_id=w.id
        where w.source_id in (select id from reports)),
    (select count(distinct subject) from audit_event where subject in (select id from reports))
"""


class GuardTests(unittest.TestCase):
    def test_invalid_targets(self):
        for db, port in [("production", 18080), ("pighealth", 18326), ("muzhi_qa_demo_test", 18080)]:
            with self.assertRaises(RuntimeError):
                Story(db, port)

    def test_missing_receipt_cannot_write_in_check_mode(self):
        story = Story("pighealth", 18080)
        story.check_only = True
        with self.assertRaisesRegex(RuntimeError, "Missing demo step"):
            story.post("worker", "missing", "/incidents", {})


def replay(db, port):
    require(db.startswith("muzhi_qa_demo_"), "This test advances a task. QA database required.")
    for attempt in range(2):
        story = Story(db, port)
        story.check_local()
        try:
            story.login()
            story.setup()
            story.workflow()
            story.prevention()
            story.verify()
            task = story.linked("inspection_task", "plan_id", story.done("manager", "round-0"))
            if attempt == 0:
                require(story.read(BASELINE) == "84|5|1|3|1|1|2|3|5|5", "Unexpected initial scenario")
                story.post("worker", "qa-start", "/inspection-tasks/"+task+"/start", {})
            else:
                require(story.created == 0, "Replay produced new business commands")
            require(story.read(f"select status from inspection_task where id='{task}'") == "STARTED",
                    "Expected the manually started inspection to remain in progress")
        finally:
            story.close()
    print("QA replay and manual progress verified")


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--database", required=True)
    parser.add_argument("--port", type=int, required=True)
    args = parser.parse_args()
    replay(args.database, args.port)
