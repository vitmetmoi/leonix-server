# Server Agent Instructions

## Required verification

Before finishing any server task that changes Java code, always:

1. Add or update a focused unit test for the behavior changed.
2. Run the focused test when practical.
3. Run `gradle compileJava` from the `server` directory before reporting completion.
4. Report any test or compilation failure instead of claiming success.

For request-audit changes, tests must cover both successful persistence and failed-request persistence, including failures that occur before an `AiJob` entity is saved (for example, wallet credit reservation failures).
