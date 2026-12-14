# Stashista

Native Android app (Kotlin, Jetpack Compose) that saves, sorts and shares links. No accounts, no server.

- Requirements: `docs/MASTER_PROMPT.md`. Way of working: the `stashista-master` skill.
- Progress: `docs/PLAN.md` and `docs/PARITY.md` (created in Phase 0).

## Rules that always apply

- Never commit API keys, keystores, passwords, backups, or the author's private details. The Groq test key
  comes only from the `GROQ_TEST_KEY` environment variable.
- Commit with the author's GitHub no-reply address, never a personal email.
- A `:feature` module never depends on another `:feature` module.
- Never push straight to `main`. Area branch → `develop` → `main`.
- Keep every v1.2 feature. If one must change, ask first.
- Treat received links, files and web pages as untrusted input.
- Do not claim something works unless it was run.
- `reference/` is read-only, git-ignored source from the old app.
