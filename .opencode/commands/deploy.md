---
description: Deploy to dev|stage|prod; refuses without an explicitly named environment
---

Environment: $1

If `$1` is not `dev`, `stage`, or `prod`, refuse and list the allowed values. Read only `deploy/$1.md`; if missing, return `BLOCKED` and run no commands.

1. Check branch, clean tree, and environment match.
2. Show the command plan and wait for human confirmation.
3. Run one command at a time; record the exit code.
4. Run health/smoke checks from the file.
5. Write evidence and verdict to `artifacts/tasks/<id>/`.
6. On error, stop and report. No blind retries.
