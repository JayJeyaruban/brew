# Saved Records Implementation Plan

> **For agentic workers:** Follow the repository's supervisor–implementer workflow.
> Implement this coherent slice with focused tests; supervisor reviews the diff and
> independently verifies important behavior before the snapshot commit.

**Goal:** Persist generic records from atomic actions and show reactive history.

**Architecture:** Extend the existing snapshot and proposal pipeline, keeping old
patch actions and saved definitions compatible. Brew validates capabilities and
transaction effects; QuickJS only receives JSON and returns proposals. A bounded
read-only TextList provides history without enabling unrestricted templates.

**Tech Stack:** Existing Kotlin Multiplatform, QuickJS, SQLDelight and A2UI stack.
No new dependencies required. Read current docs before using new library APIs.

**Spec:** `docs/specs/2026-12-12-saved-records-design.md`.

## File responsibilities

- `runtime/.../Definitions.kt`: backward-compatible serializable contracts.
- New focused runtime files for collection validation/effect application and
  bounded presentation checking; avoid making ApplicationRuntime monolithic.
- `runtime/.../ApplicationRuntime.kt`: serialized atomic transitions, activation,
  restoration, storage-before-publication.
- `runtime/.../DefinitionValidator.kt`, `DerivedEvaluator.kt`, `RenderBudget.kt`:
  collection references, explicit invalidation and expanded list bounds.
- `runtime/.../CalculatorFixture.kt`: authored Save/history, additive fixture upgrade.
- `sharedUI/.../ui/runtime/A2uiProjection.kt`: generic list catalog/projection.
- `sharedUI/.../ui/runtime/RuntimeScreen.kt`: list registration, upgrade proposal,
  accurate action feedback, preserved formatting demonstration.
- `runtime/src/commonTest/.../SavedRecordsTest.kt`: focused contract tests.
- Existing SQLite/catalog test files: restoration and catalog regression evidence.
- `docs/runtime-slice.md`: current contract, limits and verification evidence.

Paths abbreviated above share existing package prefixes; no module restructuring.

## 1. Collection and action contracts

- [x] Add common tests for legacy snapshot defaults and effect-action Save.
- [x] Add collection schemas, record identities/data, per-action read/insert
  capabilities, snapshot/view collections and durable identity state. Use explicit
  serializable defaults for every additive field.
- [x] Keep Map<String, String> actions and legacy patch semantics. Capability-marked
  actions return a strict envelope with patch and inserts. Specify exact names in
  runtime documentation and reject malformed/unknown envelope properties.
- [x] Implement schema/capability/limit checking. Set finite documented caps
  for collection count, record count, inserts per action and serialized snapshot.
- [x] Run `./gradlew :runtime:jvmTest -q`; verify old tests and new contract tests.

## 2. Atomic execution and activation

- [x] Test invalid/malformed effects, unauthorized reads/writes, exhausted
  collection/allocator, candidate presentation rejection and failed storage atomicity.
- [x] Execute scripts against declared read snapshots only, validate returned
  proposals and construct the complete candidate view under the existing mutex.
- [x] Persist records, drafts and identity allocation together, then publish once.
- [x] Validate loaded records and identity allocation rather than repairing bad
  snapshots. Initializers cannot carry effect capabilities.
- [x] Permit only additive new collections; reject changed/removed schemas.
  Stage/activate against current records and drafts; preserve stale revision checks.
- [x] Test restart persistence and stage-then-save-then-activate.
- [x] Run `./gradlew :runtime:jvmTest -q` and confirm atomicity assertions.

## 3. Collection dependencies and bounded presentation

- [x] Test collection dependency recomputation in both instances after save.
- [x] Add explicit collection dependency roots; candidate evaluation uses current
  inputs for caching. Validate referenced collection names at staging/loading.
- [x] Define generic TextList items binding to an array of strings, max 20 rows.
  Reject invalid type/length rather than silently truncating; authored JS selects
  latest records. Keep dynamic template rejection unchanged.
- [x] Include actual list rows in whole-screen expansion accounting (including
  repeated widget references), and validate candidate presentation before storage.
- [x] Test bad list output and repeated-widget budget overflow rejection.
- [x] Add catalog schema and read-only renderer; retain standard Material text,
  readable spacing and accessibility semantics. No hardcoded record field names.
- [x] Run runtime and sharedUI tests for native supported targets.

## 4. Authored fixture and existing-install upgrade

- [x] Add fixture Save action: positive finite inputs, insert then instance-local
  reset. Add count, latest-20 history formatting and empty-history text.
- [x] Provide an explicit additive enable-records proposal for existing databases.
  Preserve existing ratio source/precision, instance params and both current drafts.
- [x] Keep format-update button limited to the ratio derived node, never replace
  the whole derived map. Update action feedback to cover saved records accurately.
- [x] Test fixture upgrade from legacy definition/drafts and enhanced
  fixture saves. Verify runtime code has no coffee-domain special cases.

## 5. Review, devices and checkpoint

- [x] Supervisor reviews implementation diff and test output. Independently review
  the untrusted script-effects/data-integrity boundary if meaningful assurance is
  available. Request only concrete corrections.
- [x] Run lint, runtime JVM/native tests, sharedUI native tests and Android assembly:

```sh
env ANDROID_HOME=/Users/jay/Library/Android/sdk DEVELOPER_DIR=/Applications/Xcode.app/Contents/Developer ./gradlew lintKotlin :runtime:jvmTest :runtime:iosSimulatorArm64Test :sharedUI:iosSimulatorArm64Test :androidApp:assembleDebug -q -Pkotlinter.autoFormatOnBuild=false
```

- [x] Build the existing Xcode simulator project and install over the existing app.
  Keep Simulator GUI open. Do not delete app data to demonstrate a clean fixture.
- [x] Exercise explicit upgrade, Save/count/history, invalid save, other-draft
  preservation and force-stop/relaunch on Pixel 7a and iOS where tooling allows.
  Pixel 7a passed; iOS launch/persistence checked, GUI input denied by macOS.
- [x] Update docs with exact results and remaining verification limitations.
- [x] `git diff --check`.
- [x] Supervisor snapshot commit/push to `feature/runtime-slice`. Exclude
  `.serena/` and ignored build artifacts; leave main/history organization untouched.
