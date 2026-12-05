# GKD selector reference compiler — GPL-3.0

Source: https://github.com/gkd-kit/gkd/tree/301e7e0a2aeb6ede954dcb93dbf53e56ae45a57d/gkd-selector

Copyright belongs to the GKD contributors. The upstream root `LICENSE` is reproduced at
`../licenses/GKD-GPL-3.0.txt` and as this project's `../LICENSE`. The project owner explicitly
approved GPL-3.0 distribution for this integration. Original file hashes and adapted file hashes
are recorded in `upstream.json`.

Changes by this project: JVM-only Gradle build, removal of JS export annotations, mapping JS static
exports to JVM static exports, replacement of the platform regex hook with RE2/J and explicit limits,
and a bounded diagnostics facade. The scanner/matcher compiler sources otherwise retain upstream
logic. RE2/J does not accept Java backreferences/lookaround; such patterns fail rather than silently
change semantics. The reference compiler is used for diagnostics and bounded immutable-tree runtime matching;
this is not a claim that the app's subscription scheduler supports every GKD rule or action.
The project's compound-rule bridge follows the grouping/first-target semantics documented in the
pinned app's `gkd-app/src/commonMain/kotlin/li/gkd/app/matching/query/RuleSelectorMatcher.kt`,
including its any-hit behavior for both exclusion lists; no additional upstream app source is bundled.

RE2/J: https://github.com/google/re2j — BSD-3-Clause; see `../licenses/RE2J-LICENSE.txt`.
Kotlin runtime: Apache-2.0; see `../licenses/Kotlin-Apache-2.0.txt`.

The pinned `commonTest` suite is also retained. Its `TestNode` drops test-only kotlinx
serialization annotations/adapters; `SelectorTestFixture` expresses the same JSON5 tree as Kotlin
constructors. Other upstream test bodies are unchanged. No upstream passing result is presumed:
this project's RE2/J platform hook must pass the retained suite in hosted CI.

Kotlin 2.1 compatibility adaptations (upstream uses Kotlin 2.4): `BuiltinMembers.evaluate`
and `ValueEvaluator.finishCall` use equivalent block bodies; `TypeCheckCollector` uses an explicit
private mutable list/read-only getter; inline-lambda break/continue sites use equivalent null-checked
local variables. These avoid upgrading the Android build toolchain merely for compiler syntax.

The upstream simple-regex optimization also enforces the same 4096-character input bound as the
RE2/J hook; optimization may not bypass resource limits.


Local checkpoint-only observer adaptation: the immutable-tree runtime needs a budget tick for every
original observer event, but does not consume event objects or expression strings. SelectorObserver
now defaults checkpointOnly=false and keeps the original detailed record behavior. Ten original
record sites retain their enabled guards and use an inline recordOrCheckpoint helper. Only the
runtime budget observer opts in, invokes the same tick at each event site, and skips constructing
the discarded event/pretty-printed expression. Matching operands, adapter reads, event checkpoint
counts, short circuits and limits remain. NodeAdapter, SelectorObserver, CompiledUnitSelector,
SelectorProgram and PropertySelector have updated local hashes; original upstream hashes remain.
This is a local optimization, not an upstream change or a guarantee against OS scheduling stalls.
The original explanation tests are unchanged; new local differential tests cover targets, read order,
checkpoint order, budget cutoffs, disabling and seeded trees for detailed vs checkpoint-only modes.
