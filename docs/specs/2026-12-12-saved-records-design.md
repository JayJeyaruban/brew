# Saved records checkpoint

## Approved scope

Extend the persisted calculator slice with generic record collections, atomic
save-plus-draft changes, collection-backed derivation, and bounded live history.
No inference, record edits/deletes, arbitrary queries, or schema migrations.

## Data and capabilities

Application definitions declare named collections with required primitive fields
using the existing FieldType contract. Snapshot/view collection data is separate
from instance drafts. Missing collection metadata in older serialized definitions
and snapshots defaults to empty; never replace an existing saved application.
New empty collections may be added through staged activation. Existing collection
schemas cannot be changed or removed. Activation preserves current records and
drafts, including changes made after staging.

Keep existing patch-returning actions working. Explicit per-action capability
metadata opts an action into the new effect contract: declared collection reads
are passed as bounded JSON snapshots; declared collection inserts may be proposed
alongside an instance-local draft patch. Reject unknown envelope keys, undeclared
writes, invalid records, and malformed patches. Initializers remain patch-only and
cannot read or mutate collections. Scripts never receive SQL, files, network,
other instances' drafts, or host mutation callbacks.

Brew assigns persistent unique record IDs and preserves insertion order. Bound
collections and transaction payloads; collection overflow rejects the transaction
rather than dropping old data. Persist records, identity allocation and drafts in
the existing atomic SQLite snapshot. Validate and derive the entire next view
before persistence; publish only after storage succeeds. Failed scripts,
validation, derivation, rendering validation, or storage leave state unchanged.

## Dependencies and history

Derived inputs may explicitly reference a declared collection. Collection changes
invalidate consumers in every instance, even when that instance's draft did not
change. Unrelated computations retain existing dependency-cache behavior.

Use a generic read-only TextList component bound to an array of strings, bounded
to at most 20 displayed rows. Its output is charged against the existing expanded
render budget before publication, including repeated Widget occurrences. Stock
dynamic templates remain rejected. No row actions, writable controls or nested
surfaces inside list rows. Authored JavaScript formats records into display rows;
the renderer contains no coffee-specific fields or formatting.

## Demonstration and UX

Retain the existing Material runtime-lab styling and two independent calculators.
The authored fixture adds a Save action, shared saved-record count, and latest-20
history. Save validates positive finite dose/yield and atomically inserts a record
and resets only the originating draft to its instance defaults. Other drafts stay
untouched. Empty history has an explicit no-records message. Invalid saves show
the existing rejection feedback without altering records or drafts. Successful
saves clearly confirm completion; no network state is involved.

New installations seed the enhanced fixture. Existing installations expose an
explicit additive definition proposal to enable records while preserving drafts
and the current ratio-format source. Shared-format updates must preserve the new
derived nodes and collections. Do not delete or overwrite device databases.

## Acceptance

Prove save/reset isolation; cross-instance count/history invalidation; stable IDs
and records after restart; legacy snapshot loading; additive activation; rejection
of unauthorized/malformed inserts, collection schema changes and overflow;
storage-failure atomicity; stale-proposal behavior; and bounded rendering.
Use focused common runtime tests and existing SQLite/catalog tests, then lint,
Android assembly, native tests and Xcode build. Exercise Save, invalid input and
relaunch on the available phone and visible iOS Simulator where tooling permits.
Record actual evidence and any interactive-testing limitations before pushing.
