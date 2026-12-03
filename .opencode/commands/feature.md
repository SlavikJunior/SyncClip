---
description: Feature: AC → developer → checks → reviewer → verdict
---

Task: $ARGUMENTS

Budget: 30 min · 1 retry per step · stop at 15 files / 400 lines · 1 question then `BLOCKED`.

1. Read `AGENTS.md` and relevant skills; state AC and checks (no AC — ask).
2. Launch `developer` with AC, boundaries, and budget.
3. Run project checks; attach command + exit code to every AC.
4. Launch `reviewer`; findings and verdict only, no edits.
5. Write `plan.md` and `verification.md` to `artifacts/tasks/<id>/`.
6. Verdict: `pass`, `fail`, or `BLOCKED`. Never "done".
