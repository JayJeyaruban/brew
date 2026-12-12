# Persisted runtime slice

## Agreed scope

Two instances of one persisted brew-calculator widget. Brew owns independent
editable drafts; a persisted JavaScript transformation derives ratio and a
persisted JavaScript action resets to instance parameters. A2UI renders a screen
and nested per-instance surfaces. Custom input renderers route edits to Brew.
Restart restores definitions and drafts. A valid shared-definition revision
updates both instances without losing drafts; an invalid revision leaves the
active application intact. No inference, collections, schema migration, charts,
chat, annotation, or Cupertino catalog in this slice.

## Workflow

Supervisor delegates substantial implementation, reviews diffs and verifies
critical behaviour. Implementers use test-first development and consult current
library documentation before introducing APIs. Keep changes in this worktree;
do not commit or modify other worktrees. Do not fork A2UI. Android and iOS are
the required app targets; retain JVM as a headless test harness. Web is optional
and can be dropped if retaining it complicates the slice. Dependency and
toolchain upgrades are authorized.

## Stages

1. **Bootstrap:** confirm baseline; choose compatible released A2UI/QuickJS
   dependencies; add a headless JVM test target or module if needed. Inspect
   published artifacts, not just upstream main. Choose coherent supported
   versions and report concrete platform/toolchain constraints.
2. **Runtime:** serializable generic definitions, state/dependency execution,
   constrained QuickJS adapter, SQLite-backed atomic snapshot persistence,
   staged revision validation/activation. Keep JS evaluation off the UI thread,
   bounded in memory/time/stack, and isolated per execution. Failed script,
   validation or persistence must not publish partial state. Test real JS and
   real SQLite in addition to fakes.
3. **Presentation:** persisted sample definition, custom input renderer,
   nested Widget renderer and generic action dispatch; app startup/restoration,
   progress/error states and a minimal definition-update demonstration. Sample
   arithmetic/reset behaviour belongs in JS, not Kotlin.
4. **Verification:** isolation/recompute/reset/restart tests; valid/invalid/stale
   activation tests; cycles and malformed JS; Android build and iOS compile/run
   where tooling permits. Inspect UI and perform a scoped security review.

## Responsibility boundaries

- `runtime` (headless): definition models, validation, serialized mutation lane,
  persistence contracts, JS contracts and execution. No renderer state authority.
- `sharedUI/.../runtime`: A2UI projection/registry, lifecycle integration and
  platform factories where required by dependency targets.
- Persistence stores definition revision plus writable instance state coherently;
  derived values can be recomputed. Opening existing storage must not reseed it.
- Activation retains drafts and rejects incompatible/destructive state changes.
  Definition rollback is not advertised as data rollback.

## Acceptance evidence

Implementation stages 1–3 are complete. Stage 4 has passing Android assembly,
JVM runtime tests, iOS runtime/catalog tests and Xcode simulator build. iPhone
launch and nested-surface rendering were inspected. A connected Pixel 7a also
passed interactive edit/isolation, per-instance reset, shared-format publication,
invalid-proposal rejection and force-stop/relaunch persistence checks. iOS
interactive edit/button flows remain a manual check.
An independent security review's cross-surface expansion finding was addressed
with a global render budget and a focused regression check. Dynamic templates
are deliberately refused in this first static-composition slice.

- Two instances can differ; an edit affects only its own ratio.
- Empty/invalid/zero input does not crash or yield a non-finite displayed ratio.
- Reset runs persisted JS using each instance's defaults.
- Reopening SQLite restores the active revision and drafts.
- Shared definition update changes both instances; invalid/missing-action and
  stale proposals leave current state and storage unchanged.
- Inputs and nested surfaces use the released library's public extension APIs.
- Record exact executed checks and distinguish compile, automated tests and
  interactive platform verification. Missing tooling is a limitation, not a pass.
