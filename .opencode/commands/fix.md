---
description: Bugfix: reproduce → failing test → minimal fix → verdict
---

Task: $ARGUMENTS

Budget: 30 min · 1 retry per step · stop at 15 files / 400 lines · 1 question then `BLOCKED`.

1. Reproduce the defect; state the AC and how to verify it.
2. Launch `developer`: failing regression test first, then the minimal fix.
3. Run checks; attach evidence: failed before, passes after, others green.
4. Launch `reviewer`: the fix must not mask the defect or break a contract.
5. Write `plan.md` and `verification.md` to `artifacts/tasks/<id>/`.
6. Verdict: `pass`, `fail`, or `BLOCKED`.
