# CLAUDE.md: agent rules for this repository

## Project context
- Enterprise Data Lake portfolio project (fictional insurer "Nexus Insurance").
- Design source of truth: `docs/architecture/technical-specification.md`.
- Accepted decisions: `docs/decisions/` (index in `README.md` there).
- Follow the accepted ADRs. Do not start implementing a milestone whose open questions are still unanswered.
- Pipelines are Python and SQL. Only `services/` is Java (Spring Boot, Java 21, Maven).

## Commit rules

### 1. One logical change per commit
Every separate change gets its **own commit**. Never bundle unrelated changes into one commit "for everything".

A "logical change" is the smallest unit that makes sense on its own and could be reverted on its own. Examples:

| Work done in one session | Commits |
|---|---|
| Added the Maven parent POM, the `customer-service` module and a `.gitattributes` file | 3 commits |
| Updated the spec **and** wrote a new ADR file | 2 commits (spec, then ADR) |
| Fixed a bug and added the test that proves it | 1 commit (a fix and its test belong together) |
| Renamed a function used in 5 files | 1 commit (one change, even across many files) |

When a task touches several concerns:
- Stage files by explicit path (`git add <paths>`). Do not use `git add .` or `git add -A` when more than one change is pending.
- Commit in dependency order, so the repository is in a working state after every commit.
- If one file contains two unrelated changes, split the work so each commit contains only one of them. Interactive `git add -p` is not available to the agent, so write or apply the changes in separate steps instead.

### 2. Commit message format (Conventional Commits)
```
<type>(<scope>): <short summary in imperative mood, max ~72 chars>

<optional body: what and why, not how>

Co-Authored-By: ...   (attribution trailer, when the agent made the commit)
```
- **type:** `feat`, `fix`, `docs`, `test`, `refactor`, `chore`, `build`, `ci`, `perf`
- **scope:** the area touched: `spec`, `adr`, `services`, `customer-service`, `policy-service`, `payment-service`, `claims-service`, `data-api`, `generator`, `ingestion`, `processing`, `dq`, `orchestration`, `infra`, `storage`, `monitoring`, `tests`
- Examples:
  - `docs(adr): add ADR-024 bucket per layer`
  - `build(services): add Maven parent POM with enforcer and JaCoCo`
  - `feat(ingestion): add incremental customer extractor with watermark`

### 3. Before every commit
- Run `git status` and `git diff --staged`. Confirm that the staged changes are exactly the one intended change.
- Never commit secrets or local-only files: `.env`, keys, credentials, `data/external/` (raw public datasets), build output (`target/`, `__pycache__/`), or IDE files.
- Run the relevant tests or build for the change when tooling exists for it (`./mvnw -pl <module> -am verify`, `pytest <path>`). Do not commit knowingly broken code.

### 4. Pushing and history
- Push only when the user asks.
- Never force-push `main`, and never rewrite history that has already been pushed.
- When reporting, list the commits made (hash and subject line).
