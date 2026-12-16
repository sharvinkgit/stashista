---
name: stashista-master-v2
description: "Master playbook for building and updating the Stashista Android app. Routes each job (planning, design, Compose UI, data, sharing, security, testing, GitHub, review) to the right installed skill and subagent. Use at the start of any Stashista task and whenever switching to a new kind of work."
---

# Stashista master skill (v2)

This is the updated copy of `stashista-master`. The original file is unchanged. Changes in v2: the three
skills installed on the author's computer on 2026-12-16 are listed as installed, with their risks, and
they have routing rows. The rules about scanning and asking the user still apply.

The requirements are in `docs/MASTER_PROMPT.md`. This skill says **how** to work: which skill to load,
which agent to use, and how to check the result. Load only the skills a task needs; loading all of them
wastes tokens.

## Always on

- **ponytail**: the smallest change that fully solves the task. Reuse ported v1.2 code first, then the
  platform, then an installed library. Never cut validation, security, accessibility or data safety.
- **Plain English** for anything the user reads. They are learning GitHub and Android.

## Which skill for which job

| Job | Skill |
|---|---|
| Plan a large change, write a design document | `egm-brainstorm`, then `egm-draft` |
| Independent review of a plan or design | `egm-review`, then `egm-resolve` |
| Small feature or bug fix | `egm-lite` |
| Compare documents with the code | `egm-drift-report` |
| Open question for the user | `grill-me` (only when the user asks for it) |
| Look, palettes, layout, copy | `impeccable`, then the principles in `unslop` (see note) |
| Look of a web page (only if the task includes a website) | `design-taste-frontend` (see note) |
| Motion | `compose-animations`; `remove-animations` if it feels busy |
| Reusable composables | `compose-component-design` |
| Screen state and side effects | `compose-state-and-effects` |
| Slow or janky UI | `compose-performance`, `jetpack-compose-performance` |
| System bars and insets | `edge-to-edge` |
| Coroutines and Flow | `kotlin-concurrency-and-flow` |
| Kotlin types and module interfaces | `kotlin-api-design` |
| Incoming links and files, exported components | `android-intent-security` |
| Permissions | `android-permissions-security` |
| Test setup and screen tests | `testing-setup`, `compose-ui-testing-patterns` |
| App freezes | `anr-audit-and-fix` |
| Play Store rules | `play-policy-insights` |
| Review a change | `ponytail-review`, plus `code-review` for risky changes |
| Security review of a branch | `security-review` |
| Whole-project check before release | `ponytail-audit`, `ponytail-debt` |
| Map a codebase: how parts connect, what depends on what | `graphify` (see note) |
| Read a public web source: GitHub repo or issue, YouTube subtitles, V2EX | `agent-reach` (see note) |

Notes:
- `unslop` is written for web pages. Use its audit and principles; ignore its HTML, CSS and browser steps.
- `design-taste-frontend` is for web pages only. Do not use it for Compose screens.
- If a skill is missing, say so and continue with the rules in the master prompt. Do not install a
  replacement without scanning it and asking the user.

## Installed tools and their risks

These were installed on the author's computer on 2026-12-16, at the author's request. They were **not**
scanned with skillspector first, which this file normally requires. Treat them as provisional until a scan
is recorded in `docs/` (see "Scan any new skill first" below).

| Tool | Status | Risk to know about |
|---|---|---|
| graphify (`/graphify`) | Installed (pip package graphifyy 0.9.130). The scanner rated it "do not install" | It downloads a package when it runs. Its one-line command starts a graph of the whole project folder, so run it only on the folder you mean. |
| design-taste-frontend (taste-skill) | Installed. The scanner rated it "do not install" | It is for web pages only. Its Stop hook runs a local `gate.mjs` after every reply, and some of its scripts open a headless browser on localhost and download icon packages from a CDN. |
| agent-reach | Installed. Default channels only | It can copy browser logins. Do not add a login channel (Xiaohongshu, Reddit, X and others) without the user's OK, and never let it read a password. |
| freellmapi | Built on the author's computer for testing. Not installed as a skill | A separate server that holds provider API keys. It fetches a model catalog from the internet every 12 hours. Not part of the Stashista app. |
| context-mode | Not installed. The user declined it on 15 Dec 2026 | Runs a large bundled program on every tool call and needs Node.js. |
| mobile-app-ui-design | Installed on 2026-12-16 | One SKILL.md of mobile UI/UX design guidance, no scripts. |
| egm (elephant-goldfish-model plugin) | Installed as a Claude Code plugin on 2026-12-16 | Design drafting and review with fresh subagents, which costs extra usage. |

Scan any new skill first:
`%USERPROFILE%\tools\skillspector\Scripts\skillspector.exe scan <folder> --no-llm -f json`

Scan the three installed skills with that command, and record the results in `docs/` before using them on
real work. If a scan says "do not install", stop using that skill and tell the user.

## Which agent

| Work | Agent |
|---|---|
| Structure, contracts, hard decisions | `lead-architect` |
| Look, logo, palettes, mockups | `product-designer` |
| Sharing formats, backup, shred, untrusted input | `security-engineer` |
| Building one module | `feature-builder` |
| Checking before merge | `code-gatekeeper` |
| Strings, icons, simple tests, docs | `small-task-runner` |
| Branches, pull requests, tags, releases | `github-manager` |
| Authorship line | `signature-keeper` |

Useful extra agents at user level: `kotlin-specialist`, `debugger`, `performance-engineer`,
`accessibility-tester`, `test-automator`, `security-auditor`.

## Saving Claude usage (user decision, 16 Dec 2026)

Pick the smallest model that can do the job well. Claude always checks what comes back before it is
committed; free-model output is a draft, never proof (it is often confidently wrong).

| Job | Who does it |
|---|---|
| Commit text, PR text, release notes, string drafts, labels, short descriptions | free model, `small` |
| Summaries of logs or long files, test-case ideas, first look at one file | free model, `medium` |
| Second opinion on a diff before the gatekeeper | free model, `large` or `panel` |
| Strings, icons, renames, docs, simple tests | Claude agent with `model: haiku` |
| Building one module, normal fixes | Claude agent with `model: sonnet` |
| Architecture, security, a task that failed twice | Claude agent with `model: opus`, high effort |

Free models (local FreeLLMAPI router, development only; the app never uses it):
- Start it: `powershell -File %USERPROFILE%\tools\freellm-start.ps1` (serves http://127.0.0.1:3001).
- Ask it: `powershell -File %USERPROFILE%\tools\llm.ps1 -Tier small|medium|large|panel -Prompt "..." [-File path]`
- Provider keys come from user environment variables (`GROQ_TEST_KEY`, `GEMINI_API_KEY`,
  `CEREBRAS_API_KEY`, `OPENROUTER_API_KEY`, `MISTRAL_API_KEY`, `NVIDIA_API_KEY`); restart the router after adding one.
- Never send keys, keystores, backups or the author's private details. The repo is public, so its code may be sent.
- If the router is down or rate-limited, do the job with a Claude agent instead of waiting.
- What worked (16 Dec 2026): `medium` gave a correct two-line Kotlin fix in 2 s; `panel` gave a sound security yes/no in 21 s. What did not: `large` (a reasoning model) rambled and gave no verdict on a whole-file review. Use free models for small exact edits and yes/no checks on one file, with a precise prompt; never for multi-file features or as the only review.
- Running Claude Code itself on free models (a separate CLI install) was blocked by the permission check; it needs the user's explicit OK.

## Remembering context: elephant and goldfish

- **Elephant:** one lead session keeps the plan, contracts and parity table in `docs/`. Write decisions
  down there as they are made, so a new session can continue.
- **Goldfish:** reviews are done by a fresh agent that gets only the change, the requirement and the
  contract, not the reasoning behind it. That is how it notices what the builder missed.

## The loop for every task

1. Read the requirement and the parity row. Read the matching v1.2 code in `reference/`.
2. Brief one agent: goal, allowed files, contract, tests, report format.
3. Build the smallest complete change, with its tests.
4. Run the module's tests, then build the app.
5. Gatekeeper reviews. Fix. After two failures on the same check, use a stronger model.
6. Merge, update `docs/PARITY.md`, move on.

## Stop and ask the user

- Approval of the Phase 0 plan, look and logo
- A download over 3 GB, anything that costs money, new accounts
- Making something public, publishing a release, deleting a branch
- Dropping or changing a feature, or weakening a safety rule
- Passwords and sign-ins: the user always does these themselves
- Adding an agent-reach login channel, or letting any tool copy browser logins
- Installing any new skill or tool, or running a skill that a scan rated "do not install"
