# Persisted runtime slice

The app opens two instances of one calculator definition. Edit dose/yield, reset
either draft, restart, then publish a ratio-format update. Both instances update
without resetting their drafts. “Try an invalid definition” must leave the active
revision unchanged.

## Boundaries

- `runtime`: serializable definitions, writable instance state, explicit derived
  dependencies, JavaScript execution, staged activation and SQLite persistence.
- `CalculatorFixture.kt`: the initial authored application, including its JS.
  The runtime has no dose/yield/ratio special cases. The fixture seeds only empty
  storage; it does not overwrite an existing saved application.
- `sharedUI/.../ui/runtime`: renderer projections, custom controlled text inputs,
  nested Widget surfaces, and the small demonstration shell.
- One SQLite row stores the active definition and drafts together. Scripts and
  derived values are validated/computed before persistence; publication follows
  successful storage. Activation reuses current drafts and rejects stale revisions.
- Actions currently receive `{state, params, event}` and return a field patch.
  They cannot access other instances, SQL, files or network APIs. Collections and
  data-query capabilities are intentionally outside this slice.

## Intentional limits

Android and ARM64 iOS are app targets; JVM is for tests. The stock A2UI dependency
is unmodified, pinned to 0.3.0's binding format (`path`, not current-main `@path`).
The catalog exposes Text, Row, Column, Card, Divider, Button, TextField and Widget.
Other writable controls are not advertised until they have Brew-owned adapters.
Static composition is bounded across surfaces to 2,048 occurrences and depth 64;
dynamic list templates are deferred. Schema/instance migrations are rejected.

QuickJS engines are fresh per execution, with source/input/output limits, an
8 MiB engine heap, stack limit and a cooperative 200 ms interrupt deadline. This
is an in-process capability boundary, not process isolation or a hard realtime
guarantee. There is no AI inference, general rollback, external import API or
production-ready Cupertino catalog yet.

## Checks

```sh
./gradlew lintKotlin :runtime:jvmTest :androidApp:assembleDebug
./gradlew :runtime:iosSimulatorArm64Test :sharedUI:iosSimulatorArm64Test
```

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
after force-stop/relaunch. The app was left open with default drafts and the
original two-decimal format at revision 3. iPhone simulator launch/rendering and
native runtime/catalog tests passed; interactive iOS controls are not yet checked.
