# Releasing

The steps for each new version `X` (for example `0.1.0-alpha.4`), starting from what is on `main`.

1. Set `version=X` in `gradle.properties` and in the placeholder of `.github/ISSUE_TEMPLATE/bug_report.yml`.
2. Write `docs/releases/vX.md`: what changed since the last version, and the install line with the new jar name.
3. `tools/check.sh`, with every check passing, then `./gradlew build`. The jar is `build/libs/reshader-X+mc26.3.jar`. Pumice has the same version: on its own it is
   `build/shaderpacks/Pumice-X.zip`, and the same file is inside the jar at `reshader/packs/Pumice-X.zip`.
4. Commit and push `main`.
5. Make the two instance packs from the previous ones, with the new jar and version label in place of the old:
   `ReShader-Sodium-26.3-X.mrpack` and `Visually-Cinematic-26.3-ReShader-X.mrpack`.
6. Push an orphan branch named after the short version, `<alpha.N>-release-files`, that holds only the jar, `Pumice-X.zip`,
   `release-notes.md` (a copy of `docs/releases/vX.md`), both `.mrpack` files and a short `README.md`.
7. Delete the previous version's release-files branch. (A cloud session is refused this; it is then done by hand:
   `git push origin --delete <alpha.N>-release-files`.)
8. Publish the GitHub release by hand: tag `vX` on `main`, marked as a pre-release, the notes as its text, the jar and
   `Pumice-X.zip` attached.

Third-party mods and shader packs are never committed; the instance packs only refer to them.
