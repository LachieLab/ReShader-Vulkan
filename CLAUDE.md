# ReShader: notes for whoever works here

ReShader is a Fabric mod for Minecraft Java 26.3 that loads Iris/OptiFine shader packs on the game's
Vulkan backend, with its own light pack, Pumice. Work moves between sessions (cloud, the owner's
computer) and people, and nothing but this repository travels between them. So the repository has to
say what the last one knew.

## Before starting

1. `git pull` on `main`.
2. Read `docs/HANDOVER.md` (the state now) and the top entries of `docs/DEVLOG.md` (what was done last).
3. If `git log` shows commits newer than the top DEVLOG entry, or HANDOVER's "State" does not match
   what you find, put that right first and say so.

## With every change

A change is not finished until the documents are. They go in the **same commit** as the change.

| What changed | What to write |
|---|---|
| Anything at all | A new entry at the top of `docs/DEVLOG.md` (form below). |
| Something `docs/HANDOVER.md` says: state, open questions, what is untested, how to run things, house rules | Correct that page. It describes the present; it has no history. |
| What a player sees or does: features, options, pack compatibility, limits | `README.md`, and `docs/INSTALL.md` if installing or troubleshooting changed. |
| Any feature or fix | A regression check that fails when the change is undone: a unit test, or a shot in `tools/looks` with its numbers (`docs/VISUAL-TESTS.md`, "Checked against numbers"). `tools/check.sh` is run before every build, and its list goes into the DEVLOG entry. |
| How the picture looks: a pack's lighting, colours or tone curve, or the uniforms and matrices packs read | Run the scenes in `docs/VISUAL-TESTS.md` before and after, and put what was seen in the DEVLOG entry. A new kind of scene goes into that file. |
| A Pumice option | `shaderpack/Pumice/shaders/lang/en_US.lang` and the Pumice section of `README.md`. |
| A new version | `docs/RELEASING.md`, every step; the notes go in `docs/releases/vX.md`. |
| A bug that takes more than one sitting | A file of its own, `docs/issues/NNNN-short-name.md`: what was reported, what was tried, what was found, what is still unknown. DEVLOG points to it. |
| How work is done here (this procedure, the release steps) | This file or `docs/RELEASING.md`. |

Work that changes no file (a test run, an investigation that found nothing, a decision by the owner)
still gets a DEVLOG entry if the next session would otherwise repeat it or decide differently.

### A DEVLOG entry

```
## YYYY-MM-DD: what changed, in a few words
*Where: cloud session | owner's computer | by hand. Commit(s): <short hash, or "this one">.*

- **What and why.** What is different now, and what asked for it.
- **Checked.** What was run and what was seen: driver or card, packs, with or without Sodium, tests
  passed. Numbers where there are any.
- **Not checked.** What a reader might assume was tried and was not.
- **Left open.** Anything started and not finished, or a decision waiting on the owner. Leave the
  line out when there is nothing.
```

Write what was run and seen, not what should be true. "Not tested" is a finding and is written down.

### Commit messages

A subject that says what changed, then a body with what was run. The DEVLOG entry carries the detail.

## Rules the owner has set

They are at the end of `docs/HANDOVER.md` and apply to every session. In short: every feature or fix
gets its own named branch, with no pull request unless asked; third-party mods and packs are never committed and their code is
never copied; anything posted where others read it is confirmed with the owner first. Whether a version may
be cut unasked is an open question there; until it is answered, do not.

## Building and running

`./gradlew build` needs JDK 25. How to run the game with the scripted test harness is in
`docs/HANDOVER.md` under "Running and testing".
