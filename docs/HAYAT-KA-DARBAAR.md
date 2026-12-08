# HAYAT KA DARBAAR — Agent System Architecture

Status: architecture baseline (implementation not yet merged)

## Product goal

Build a five-role agent team inside HAYAT that continuously finds useful improvements, plans work, implements approved changes, verifies results, and reports to the owner. The agents are role-specialized workers coordinated by one orchestrator—not five independent always-running chatbots.

## The five roles

| Agent | Role | Responsibilities | Must not do |
|---|---|---|---|
| SULTAN | Orchestrator / commander | Accept owner goals, break work into tasks, assign agents, maintain task state, request approvals, publish reports | Execute code or silently approve risky actions |
| USTAAD | Improvement scout | Inspect product feedback and known issues, identify UX/features/performance opportunities, write evidence-backed proposals | Modify source code or claim an untested idea is a fact |
| MAHIR | Developer | Implement one approved task in an isolated branch/workspace, add/update tests, produce a change summary | Push directly to main, change secrets, or release an APK |
| NIGEHBAAN | Independent supervisor | Check permissions, inspect proposed diffs, detect risky scope changes, audit agent actions and access | Edit the developer's work or approve its own checks |
| DIMAAGH | Research and QA analyst | Research technical options, define acceptance criteria, run tests/build checks, compare before/after results | Mark a change successful without test evidence |

## Core workflow

1. **Observe:** USTAAD and DIMAAGH review available app diagnostics, crash/test reports, owner feedback, and the approved project backlog.
2. **Propose:** USTAAD creates a proposal with problem, evidence, expected benefit, scope, risk, and acceptance criteria.
3. **Prioritize:** SULTAN ranks proposals and creates a bounded task. Owner approval is required before source-changing work starts.
4. **Guard:** NIGEHBAAN checks the task scope, permissions, branch isolation, and secret-handling rules.
5. **Implement:** MAHIR works only on the approved task in a feature branch. It must not alter unrelated files.
6. **Verify:** DIMAAGH runs unit tests, static checks, and the APK build where CI supports them. NIGEHBAAN reviews the diff and test evidence independently.
7. **Release decision:** SULTAN presents the change, test results, known limitations, and rollback plan. The owner decides whether to merge/release.
8. **Learn:** The outcome and owner feedback are saved to the local task history and used to improve future proposals.

## Permission model

- Read-only inspection: agents may inspect approved source files, test reports, and project documentation.
- Proposal creation: USTAAD and DIMAAGH may create backlog proposals.
- Source changes: MAHIR only, only after owner approval, only on an isolated feature branch.
- Review: NIGEHBAAN and DIMAAGH provide independent checks.
- Merge, production release, APK installation, deleting data, changing permissions, changing API keys/secrets, sending messages/calls/payments, or publishing externally: owner approval is mandatory.
- Never expose API keys in prompts, logs, source files, build artifacts, or agent reports. Use existing secret storage and redact values.
- Every agent run records agent name, task ID, timestamp, input summary, tool/action, result, and failure state. Do not store private chat content unless the owner explicitly enables that data source.

## Runtime design

- **Agent profiles:** role prompts, allowed tools, output schema, and token/time budget for each role.
- **DarbaarOrchestrator:** state machine that routes tasks and enforces approvals.
- **TaskStore:** local SQLite persistence for proposals, tasks, approvals, run logs, and test evidence.
- **ToolGateway:** the only route to app actions, repository operations, and build/test operations. It enforces an allow-list per agent.
- **ApprovalGate:** stores explicit owner decisions and expires stale approvals.
- **AuditLog:** append-only activity history visible to the owner.
- **ProviderRouter:** reuses HAYAT's configured AI provider routing; no provider key is copied into an agent prompt or exposed to another agent.

## Android and cloud execution boundaries

- HAYAT's Android app is the control panel, owner approval surface, local task store, and notification/report client.
- Android background execution is best-effort and subject to battery optimization and OS scheduling. The app must not promise uninterrupted 24/7 execution while the phone is off, force-stopped, or offline.
- Long-running repository work and APK builds should run in GitHub Actions or another explicitly configured worker, not inside the phone process.
- Scheduled checks may be run by GitHub Actions only after the owner enables the workflow and configures the required secrets/permissions.
- Private Local mode must block all cloud-backed agent activity. It may still show local history and locally generated reports.

## First implementation milestones

1. Add data models and SQLite tables for agent roles, proposals, tasks, approvals, and audit events.
2. Add role-specific prompts and strict JSON response schemas.
3. Add the orchestrator state machine and approval UI.
4. Add read-only repository/diagnostic tools and USTAAD/DIMAAGH workflows.
5. Add MAHIR branch-based code-change workflow behind explicit approval.
6. Add independent NIGEHBAAN diff/security review.
7. Connect CI test/build evidence and owner-facing reports.
8. Add optional scheduled operation with clear enable/disable controls.

## Definition of done

The first usable release is complete only when all five roles can be invoked through HAYAT, task state survives app restarts, approval gates are enforced, every action is auditable, Private Local mode makes no cloud request, tests cover permission boundaries, and CI produces a tested debug APK. A written architecture alone is not an implemented agent system.
