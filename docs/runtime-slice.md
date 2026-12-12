# Persisted runtime slice

New installs open two instances of the enhanced calculator definition. Existing
saved installations keep their prior definition until “Enable saved records” is
explicitly activated. Edit/save/reset, restart, then publish a ratio-format update;
the other instance's draft and current formatting source remain intact.

## Boundaries

- `runtime`: serializable definitions, writable instance state, explicit derived
  dependencies, JavaScript execution, staged activation and SQLite persistence.
- `CalculatorFixture.kt`: the initial authored application and additive saved-record
  proposal, including authored JavaScript. Runtime logic has no coffee-domain
  special cases. The enhanced fixture seeds only empty storage; it never replaces
  an existing saved application.
- `sharedUI/.../ui/runtime`: renderer projections, custom controlled text inputs,
  nested Widget surfaces, and the small demonstration shell.
- One SQLite row stores the active definition, drafts, records and ID allocator together. Scripts and
  derived values are validated/computed before persistence; publication follows
  successful storage. Activation reuses current drafts and rejects stale revisions.
- Legacy actions receive `{state, params, event}` and return a field patch.
  Actions with explicit capabilities receive those roots plus only their declared
  `collections` snapshots and must return exactly `{patch, inserts}`. `inserts` is
  a map of declared collection names to arrays of primitive-field objects. Brew
  validates all candidate drafts/records and derived values before one snapshot
  save; IDs are `record-N`, insertion ordered, and allocated only on successful
  persistence. Initializers remain patch-only. Scripts receive no host mutation,
  SQL, files, network, or other-instance drafts.
- Definitions and snapshots without collection metadata decode as empty. Additive
  collection definitions can be staged and activated against current drafts and
  records; changing or removing an existing schema is rejected. Runtime limits are
  32 collections, 32 fields per collection, 512 records per collection, 64 inserts
  per action, 1 MiB encoded definitions, and 2 MiB encoded snapshots. Overflow
  rejects a transaction; records are never evicted.

## Intentional limits

Android and ARM64 iOS are app targets; JVM is for tests. The stock A2UI dependency
is unmodified, pinned to 0.3.0's binding format (`path`, not current-main `@path`).
The catalog exposes Text, Row, Column, Card, Divider, Button, TextField, Widget,
and generic read-only TextList. TextList binds to a string array of at most 20 rows;
actual rows count against the expanded 2,048-occurrence, depth-64 budget, including
repeated widget references. Invalid bound values reject the candidate before save.
Dynamic list templates remain rejected. Schema/instance migrations are rejected.

QuickJS engines are fresh per execution, with source/input/output limits, an
8 MiB engine heap, stack limit and a cooperative 200 ms interrupt deadline. This
is an in-process capability boundary, not process isolation or a hard realtime
guarantee. Runtime execution has no inference dependency. iOS authoring is a
separate optional native adapter; Android explicitly reports it unavailable.
There is no general rollback or external import API, and the Cupertino catalog
is not production-ready.

## On-device authoring checkpoint

- iOS alone uses Apple's Foundation Models framework. Availability is checked
  before generation; each request gets a fresh `LanguageModelSession`. There is
  no cloud/PCC/API-key/HTTP path, and the model receives no files, SQL, tools,
  network capability, saved records, or runtime mutations.
- The shared authoring panel targets the first instance's widget for this spike.
  User text is capped at 300 characters, compact widget context at 6,000
  characters, and proposal output at 4,500 characters. Context contains only
  the selected widget's component topology, fields, relevant derived inputs/code,
  and collection schemas. Saved collection values are never serialized to the
  prompt. These character budgets leave room for the small response within the
  installed model's bounded context; they are not a tokenizer-level guarantee.
- The strict merge allowlist adds at most one `Text` component under an existing
  `Column`/`Row`, optionally one derived definition with executable JavaScript
  (maximum 2,800 characters), and optionally positions the child after one of
  that container's existing children. It cannot change fields, actions,
  capabilities, collections/schemas, instances, parameters, or existing
  components/calculations. Runtime validation/QuickJS checks the complete
  candidate. Generate, inspect (including generated JS), Apply, and Discard are
  explicit; staging is in-memory only. The definition revision captured before
  inference is checked under the runtime mutex, activation rechecks staleness,
  and current drafts/records are reused. Cancellation and a 90-second timeout
  cannot stage or publish late responses.
- iPhone 17 Pro Simulator (iOS 26.2, Apple Intelligence available): generated
  and reviewed help text from the local model, then applied it. The actual
  response added `In 1:2, the 2 means two units of yield for each one unit of
  dose.`; revision advanced from 1 to 2 and both original drafts rendered
  unchanged. The model omitted the optional direct-child insertion hint, so the
  text was appended to the `Column` rather than placed immediately after the
  ratio component. This confirms real simulator generation, not a mocked/canned
  response. The existing optional `brews` collection was then enabled additively
   (revision 3; no records were present). An explicit average-yield request produced
   only a literal `Text` proposal without a derived calculation; it was discarded.
   That behavior does not satisfy the average-yield example, so model reliability
   for authoring record-derived JavaScript remains a known limitation. No record
   values were sent to the model. This checkpoint proves the local integration and
   text-proposal path, not successful JavaScript authoring.
- Supervisor verification: cancellation displayed its no-changes status; a
   duplicate component proposal was rejected without changing the definition.
   Final install and cold launch retained the model-authored text, revision 3,
   both original default drafts and the empty `brews` collection. Automation test
   input was reset through the app before the final snapshot comparison. Fresh
   Gradle checks and the final Xcode Simulator build passed. The Simulator remains
   visible. Review text exposes component/binding, placement, calculation inputs
   and generated source rather than trusting a model-authored summary.
- Android installation retained its complete revision-5 snapshot, including the
  saved record and allocator. No additional Android UI interaction is claimed:
  the phone was locked during this check.

## Checks

```sh
env ANDROID_HOME=/Users/jay/Library/Android/sdk DEVELOPER_DIR=/Applications/Xcode.app/Contents/Developer ./gradlew lintKotlin :runtime:jvmTest :runtime:iosSimulatorArm64Test :sharedUI:iosSimulatorArm64Test :androidApp:assembleDebug -q -Pkotlinter.autoFormatOnBuild=false
```

Saved-record checkpoint verification (2026-12-12): the requested lint, runtime
JVM/iOS simulator tests, sharedUI iOS simulator tests, and Android assembly command
passed. Coverage includes legacy JSON defaults, additive activation and stage/save/
activate preservation, strict effects and read capabilities, failed-storage ID
atomicity, allocator bounds, SQLite ID continuity, fixture upgrade/save/reset,
invalid TextList values, and repeated-widget list-row budgets. Supervisor checks
passed: lint, 30 JVM runtime tests, 28 native runtime tests, one native catalog test,
Android assembly, Xcode simulator application build, and `git diff --check`.

Pixel 7a verification: installed over the existing app, enabled records at revision
3 without changing either draft or the ratio source, saved dose 19/yield 36 as
`record-1`, and verified origin reset plus shared count/history in both instances.
A zero-dose Save left the invalid draft, record and allocator unchanged. Reset,
ratio-format publication and cold relaunch preserved the record, allocator, drafts
and rendered history. Left at revision 5, default drafts, three-decimal ratio and
one saved record. Before/after evidence is in ignored `build/records-device-evidence/`.

The earlier iPhone baseline only covered installation/rendering; the on-device
authoring and additive records upgrade are verified in the checkpoint above.

Native builds require Xcode selected through `DEVELOPER_DIR` if it is not the
system default. Android builds require `ANDROID_HOME` or local.properties.
The iOS application can be built/run with the existing Xcode project.

For interactive verification, edit one draft, confirm the other is unchanged,
reset each to its own defaults, publish a format change, reject an invalid
proposal, then terminate/relaunch. App data is in a separate `brew-runtime.db`;
the previous experiment's `brew.db` is not migrated or replaced.

The legacy coffee-specific Kotlin models, handwritten screens and database schema
have been removed. Runtime definitions are now the sole application model; the
platform database-driver factories and existing theme are retained.

Device verification (2026-12-12): Pixel 7a passed editing/isolation, both reset
actions, shared formatting updates, invalid-change rejection and persistence
after force-stop/relaunch. On iPhone Simulator, the local model help proposal was
applied and the optional empty `brews` collection enabled; the app was left open
at revision 3 with both prior drafts unchanged and no records. The record-derived
average proposal attempts were discarded.
