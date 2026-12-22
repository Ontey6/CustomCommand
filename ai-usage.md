# Codebase Audit — CustomCommand

> **Scope:** full source tree at commit `4fae3bf` (≈4.8k LOC) — bootstrap → parsing → Brigadier build → execution →
> cooldowns → persistence, plus `/ccmd` and the updater.
>
> **Assumptions:** command configs and JS files are written by trusted admins only; GraalJS has full host access by
> design. Target platforms: Paper / Purpur / Folia 1.21.11+, Geyser/Floodgate.
>
> This document lists findings only — no code was changed.

## Legend

| Tag           | Meaning                                                                       |
|---------------|-------------------------------------------------------------------------------|
| 🔴 **High**   | Crashes, data loss, security/permission bypass, or a core feature not working |
| 🟠 **Medium** | Incorrect behavior in common edge cases, races, resource leaks                |
| 🟢 **Low**    | Minor edge cases, cosmetic issues, hardening                                  |
| 🔍 **Verify** | Depends on OnteyAPI or Paper internals that could not be inspected            |

## Top 5

1. 🔴 Command-block cooldowns crash plugin load after a
   restart — [BlockCooldownOwner](#cooldownownerblockcooldownownerjava--cooldownownerjava)
2. 🔴 A single bad requirement file prevents **all** commands (including `/ccmd`) from
   registering — [CustomCommandRegistry](#commandregistrycustomcommandregistryjava)
3. 🔴 `/ccmd reload` leaves deleted/disabled commands
   executable — [CustomCommandRegistry](#commandregistrycustomcommandregistryjava)
4. 🔴 Disabled commands can be run via
   `/ccmd cooldownless run` — [CustomCommandCommand](#plugincommandcustomcommandcommandjava)
5. 🔴 Folia races on shared `HashMap`
   state — [CommandData](#commanddatacommanddatajava), [BossBarExecution](#commandexecutionbossbarexecutionjava)

---

## Findings by file

### `cooldown/owner/BlockCooldownOwner.java` + `CooldownOwner.java`

- [x] 🔴 **Block cooldowns can't be deserialized.** `serializeExtraData()` (`BlockCooldownOwner.java:19-24`) writes `x`/
  `y`/`z` as **Strings** (YAML stores `x: '0'`), but `deserialize` (`CooldownOwner.java:79`) requires
  `instanceof Integer` and throws. The exception escapes `Main.onLoad` → any saved command-block cooldown makes the
  plugin fail to load on the next start.

### `cooldown/CooldownManager.java`

- [x] 🔴 **No per-entry error handling in `loadCooldowns`** (lines 113-123). One malformed or unknown entry in
  `cooldowns.yml` (bad type, bad duration, non-map `cooldown`) throws out of `onLoad` → plugin fails to load.
- [x] 🟠 Cooldowns are never re-loaded after `/ccmd reload`
  (see [CustomCommandRegistry](#commandregistrycustomcommandregistryjava)).
- [ ] 🟢 `cleanupSections` removes `__cooldowns__` *after* the emptiness check, leaving empty `{}` sections; it also
  re-walks the parent subtree on every removal.
- [ ] 🟢 Cooldowns are only saved in `onDisable` — a crash or kill loses them all.

### `command/registry/CustomCommandRegistry.java`

- [x] 🔴 **One build failure aborts all registration** (lines 66-112). The `COMMANDS` lifecycle handler is registered
  inside the same `try`. A `requires: javascript_reference` pointing to a missing file (or a missing `javascript/`
  folder) throws `ParseException` during `cmd.build()` → **no** custom commands and **no `/ccmd`** get registered.
- [x] 🔴 **Only `ParseException` is caught per command** (line 245). Other exceptions during parsing — e.g. the
  `IllegalArgumentException` from `CommandExecution`'s constructor when both `run-as-console` and `broadcast` are set —
  also abort everything.
- [x] 🔴 **Deleted/disabled commands stay executable after reload.** `getChildren().removeIf(...)` (line 143) only
  removes from Brigadier's `children` map, not `literals`. `getRelevantNodes` resolves via `literals`, so removed
  commands still execute (they only vanish from tab completion). CraftBukkit's `removeCommand(name)` clears all three
  maps.
- [x] 🔴 **Aliases are lost / stale after reload.** The NMS path (lines 86-88) ignores `values.aliases()` and never
  removes Paper's alias and `customcommand:<name>` nodes → aliases and namespaced labels keep running the **old** (or
  deleted) definition.
- [x] 🟠 **Static `rootNode` is never cleared** (line 77). On reload, `addChild` merges into the existing nodes: the
  **old requirement** stays (it's final), old children remain, and the old command is kept if the new one is null.
  `/ccmd cooldownless run` redirects into this stale tree, so permission changes don't apply there.
- [x] 🟠 **`cooldownStorage` is replaced by an unloaded `YamlFile`** in `getCommandFiles` (line 182). After
  `/ccmd reload`, the shutdown save rewrites the file and drops stored entries of any command not currently registered
  (e.g. one that failed to parse this time).
  <br>**NOTE**: first point fixed, second not intended to be fixed. If a command is removed, its cooldown won't be
  saved.
- [ ] 🟠 **No conflict check on raw `addChild`** (lines 88, 90). A custom command named like a vanilla or other plugin
  command gets merged into it — children grafted on, executor replaced.
- [ ] 🟠 **Folia:** `reloadCommands` mutates the global dispatcher while region threads may be parsing, and calls
  `sendCommands` for every player from the command's thread instead of each player's owning region.
- [ ] 🟢 If `createCommandsDirectoryAndExamples` throws, `cooldownStorage` is never assigned → NPE in `Main.onLoad`.
- [x] 🟢 `copyResource` never closes `connection.getInputStream()`.

### `command/CommandSectionLike.java`

- [x] 🔴 **`enabled` is ignored for child sections** in `build()`. Only `/ccmd help` respects it — a child with
  `enabled: false` is fully registered and runnable.
- [ ] 🟠 **Cooldown is consumed before execution** (line 112). Failing runs — JS errors, "can't show title to console",
  failing sub-commands — still put the sender on cooldown.
- [ ] 🟠 **Cooldowns on non-executing sections are silently ignored.** A cooldown is only checked on the section that
  executes; `cooldown` on root `tempban` with the execution in `argument:time` is never enforced, with no warning.
- [x] 🟠 **`parseExecution` runs on every execution** (line 114). Title-duration errors and missing `javascript-file`s
  surface only at runtime, as `ParseException` (a `RuntimeException` → "An unexpected error occurred"). Reference
  executions re-read the file from disk on the main thread every run.
- [ ] 🟠 **Requirement predicates can throw**
  (see [RequirementJavascriptUtil](#commandrequirementrequirementjavascriptutiljava)). They run during command-tree
  building (join, every `sendCommands`), breaking that player's command tree and flooding the log.
- [x] 🟢 `consoleOnly` checks `instanceof ConsoleCommandSender` → RCON (`RemoteConsoleCommandSender`) can't run
  console-only commands.

### `command/data/CommandData.java` - Doesn't exist anymore

- [x] 🔴 **Data keyed by structurally-equal records.** `CommandSectionLike` implementations are records, so two identical
  sections under different commands (e.g. `literal:reset` with the same config) share one `CommandData` → shared
  cooldowns, and `root`/`parent` overwritten by whichever registers last. Every execution also hashes the entire
  subtree.
- [x] 🔴 **Folia:** the static `HashMap` (`computeIfAbsent`) and per-section `lastExecutionTimes` `HashMap` are mutated
  from multiple region threads → map corruption. The check-then-set in `checkAndSetCooldown` isn't atomic, so concurrent
  runs can both pass.
- [x] 🟠 **Map never cleared.** On reload, any edit to a command (even its description) changes equality → its cooldowns
  reset (bypass), while old entries leak and still appear in `/ccmd cooldowns`.
  <br>**NOTE**: Uncertain as how to handle this; maybe save to cooldown file on reload
- [x] 🟢 `cooldown != Cooldown.ZERO` is an identity check — an explicit `cooldown: 0s` (or one that parses to zero) still
  stores an entry per execution.

### `plugincommand/CustomCommandCommand.java`

- [x] 🔴 **Disabled commands runnable via `/ccmd cooldownless run`.** The redirect targets `rootNode`, which includes
  **disabled** commands (registry lines 74-77).
- [x] 🔴 **`findSection` is broken** (lines 423-445):
    - ignores the recursive call's result and always returns the top-level match,
    - increments `index` per sibling,
    - recursing into a non-matching sibling **throws** "Couldn't find command".

  For anything beyond a bare root (`cmd sub`, `cmd <player>` — argument values never match section names) it either
  throws or marks the *root's* `CommandData` cooldownless instead of the executing section's. Cooldownless effectively
  only works for root executions.
- [x] 🟠 **Position-based input slicing.** `cutCooldownlessPrefix` and `commandsCommand` slice `ctx.getInput()` by index;
  via `/execute … run ccmd …`, functions, or extra spaces they resolve the wrong section or throw
  `StringIndexOutOfBoundsException`.
  <br>**NOTE**: Uses context-based section finding now; you can chain as many /executes or commands with redirect before
- [x] Intended - 🟠 **Plain `/ccmd commands` shows no fields.** `List.of("".split(" "))` is `[""]`, which isn't empty, so
  `sendConditional` never matches.
- [x] 🟠 **Stale `help` / `command` / `cooldownless` subtrees.** They're snapshotted in the constructor and merged (not
  replaced) on reload: removed commands remain listed, and help nodes keep the old permission lambdas (a
  newly-permissioned command's description stays visible to everyone).
- [x] 🟢 🔍 Class is `@AutoRegistered` **and** registered manually in the `COMMANDS` handler — if OnteyAPI auto-registers
  `Command` subclasses, `/ccmd` is registered twice.

### `cooldown/execution/TemporaryCooldownlessExecutionTime.java` (+ cooldownless flow)

- [x] 🟠 **"Cooldownless" run starts a cooldown.** With no previous execution time the supplier is
  `() -> ExecutionTime.basic(cooldown)`, evaluated lazily in `createNext()` → the run *starts a fresh cooldown*. With a
  previous time it restores it — inconsistent behavior.
  <br>**NOTE**: `createNext()` now returns null when no previous execution time is present
- [ ] 🟢 `serialize()` calls `convert.get()`; for the `basic` supplier this creates a new start time at save and persists
  an absolute `basic` where everything else is `continuing` → offline time counts for some entries but not others.

### `updater/Updater.java`

- [x] 🔴 **Version comparison always fails.** `isUpToDate` uses `Float.parseFloat("2.4.5")` → `NumberFormatException` →
  `false`. Any textual difference means "update available", including when the local build is **newer** (prompts a
  downgrade). Float comparison would be wrong anyway (`2.10 < 2.9`).
  <br>**NOTE**: Changed to not affect users: only equality check
- [x] 🔴 **Plugin version not bumped.** `paper-plugin.yml` hard-codes `'2.4.4'` (`expand()` has no `${version}` to
  replace), and commit `4fae3bf` ("2.4.5") bumped neither `build.gradle` nor `paper-plugin.yml` → 2.4.5 builds report
  2.4.4, and the updater keeps offering 2.4.5 to people already on it.
  <br>**NOTE**: It is, in fact, not bumped. Not an issue as the version isn't releasing yet.
- [x] 🟠 **No HTTP timeouts.** `HttpURLConnection` has no connect/read timeout and runs on the ForkJoin **common pool**
  every 5 minutes → a hanging Hangar connection permanently blocks a pool thread, one more every 5 minutes, starving
  other common-pool users.
- [ ] 🟢 `result.get(0)` takes the first version regardless of channel (alpha/beta) or ordering.
- [ ] 🟢 Warnings and stack-trace file logs repeat every 5 minutes while offline or while an update is pending (log spam,
  disk growth).
- [x] 🟢 `onJoin` checks `isOp()` instead of the `ccmd.command.custom-command.update` permission.

### `updater/Update.java`

- [ ] 🟠 **No integrity check.** Hangar provides `fileInfo.sha256Hash`, but it isn't verified. The download writes
  directly to the final file, so a failed or partial download leaves a corrupt jar in `update/` that is installed on
  restart.
- [x] 🟠 🔍 **Update may never apply.** Paper's update folder replaces a plugin jar with the **same file name**.
  Downloading `CustomCommand-2.4.5.jar` while `CustomCommand-2.4.4.jar` is installed may never be applied, or leave both
  jars.
  <br>**NOTE**: They do apply with different file names. Apparently, Paper looks at the plugin's name.
- [ ] 🟢 `fileName` / `downloadURL` from the API are used verbatim — no path-traversal check on
  `new File(updateFolder, fileName)`, no `https` enforcement.
- [ ] 🟢 Concurrent `/ccmd update download` calls write the same file in parallel.
- [x] 🟢 The console receives the success message at WARN level.
  <br>**NOTE**: Intended to stand out

### `command/execution/BossBarExecution.java`

- [x] 🔴 **Tracking map overwritten per call.** `timedBossBars.put(this, new HashMap<>(Map.of(uuid, bar)))` replaces the
  whole inner map → with `broadcast`, only the last player is tracked; the others can stack duplicate bars on repeated
  runs.
- [x] 🔴 **Default `stay-ticks` is `0`, not `-1`** (`getLong` without default). `runDelayed(..., 0)` rejects delays < 1 →
  the bar is shown, the hide task never scheduled, and the map entry blocks it from ever being shown again.
- [x] 🟠 **Entries leak on logout.** The retired callback is a no-op — a player who logs out before expiry keeps their
  map entry and never sees that bar again until restart. Permanent (`-1`) bars can never be removed.
- [x] 🟠 **Folia:** the static `HashMap` is mutated from multiple entity-scheduler / region threads.
  <br>**NOTE**: Now uses `ConcurrentHashMap`
- [x] 🟢 Record equality means identical boss-bar configs on different commands share tracking.
- [x] 🟢 The broadcast warning is logged on every run; the error message says "actionbar" instead of "boss bar".

### `command/execution/CommandExecution.java`

- [x] 🟠 **Privilege escalation to console.** When the executor is `null` (command blocks, datapack functions, `/execute`
  without `as`), commands run as **console** (line 44) — a level-2 command block gets level-4 privileges (`op`,
  `stop`, …). `MessageExecution` has the same fallback (message goes to console instead of the block).
- [x] 🟠 **Folia:** `broadcast` runs commands as every online player from the current region thread, and `runAsConsole`
  runs console commands off the global region — both violate thread ownership.
  <br>**NOTE**: Fixed multiple Folia-related bugs, not completely sure if `BlockCommandSender` is the only exception to
  this, not sure if commands mutating blocks/entities outside current region can throw.
- [x] 🟢 PlaceholderAPI is only applied when the sender is a `Player`, so `run-as-console` commands never resolve
  placeholders like `%player_name%` for the invoking player.
- [ ] 🟢 The first failing sub-command aborts the remaining ones.

### `command/requirement/RequirementJavascriptUtil.java`

- [x] 🟠 **Error hints reference a non-existent binding.** Every message suggests `player.hasPermission(...)`, but only
  `sender` and `executor` are bound. Following the hint → ReferenceError → `ParseException` inside a Brigadier
  requirement, which runs during command-tree building (join, resend), parsing and suggestions.
- [x] 🟠 **New GraalJS `Context` (and Engine) per predicate call, never closed.** Requirements are evaluated per player,
  per tree send and per keystroke → slow without JIT and leaks memory. Paper's async command-tree building also runs
  this JS and its Bukkit calls off the main thread.

### `command/execution/ExecutionJavascriptUtil.java`, `command/suggestion/JavascriptSuggestion.java`,
`util/JavascriptUtil.java`

- [x] 🟠 Same unclosed per-call `Context` as above, for every execution and every tab-completion request.
- [x] 🟠 **`playerWithName` uses prefix matching.** It's bound to `Bukkit::getPlayer(String)`, so `playerWithName("Ste")`
  returns "Steve" → scripts can act on the wrong player (e.g. tempban). Use `getPlayerExact`.
- [x] 🟢 `getFileContents` never closes its `Scanner` → file-handle leak on every reference execution/suggestion (and
  file locks on Windows). Uses `mkdir` instead of `mkdirs`.
- [ ] 🟢 Catching `ClassCastException` around the whole script also catches ones thrown inside host calls and misreports
  them as "wrong return type".

### `command/suggestion/entry/SuggestionEntry.java`, `StringSuggestionEntry.java`, `IntegerSuggestionEntry.java`

- [x] 🔴 **Map-form suggestions can't be parsed.** `deserialize(Map)` reads the key `"integer"` for **both** types, so
  the documented/serialized `{value: …, tooltip: …}` returns `null` → "Suggestions list contains invalid suggestions".
  The round trip is broken: `String.serialize` writes `value`, `Integer.serialize` writes `value` or `integer` depending
  on the tooltip.
- [x] 🔴 🔍 **Null tooltips likely crash suggestions.** `new LiteralMessage(tooltip)` is created even when
  `tooltip == null`. NMS converts non-null tooltips via `Component.literal(msg.getString())` → `literal(null)` → likely
  NPE during packet encoding, breaking every suggestion without a tooltip. Pass `null` instead of a message.

### `command/suggestion/ListSuggestion.java`

- [x] 🟢 `serialize()` puts a raw `Stream` in the map (`.toList()` missing).
- [x] 🟢 The `dynamic` flag is parsed but never used.
  <br>**NOTE**: Not intended to exist (it's the default behavior, nobody needs static completions), removed from code.

### `format/Formatter.java` + `resources/paper-plugin.yml`

- [x] 🔴 🔍 **MiniPlaceholders classes aren't visible.** MiniPlaceholders isn't declared under `dependencies` in
  `paper-plugin.yml`; Paper-plugin classloaders can't see undeclared plugins. When it's installed,
  `isMiniPlaceholdersEnabled()` is true and the next line throws `NoClassDefFoundError` → every message, title,
  actionbar and boss bar breaks.

### `util/DurationUtil.java`

- [ ] 🟠 **Silent misparsing.** A trailing number without a unit is dropped (`cooldown: 10` → `Duration.ZERO`), and
  unknown letters (`w`, `y`, uppercase `S`/`M`) are ignored without error → typos silently disable cooldowns.
- [ ] 🟢 No overflow check on `currentValue * 10`.

### `command/execution/TitleExecution.java` / `util/TitleUtil.java`

- [ ] 🟢 Without `subtitle`, no subtitle packet is sent, so the client may show a stale subtitle from a previous title.
- [x] 🟢 Durations are re-parsed on every execution (see [CommandSectionLike](#commandcommandsectionlikejava)).

### `resources/examples.yml`

- [x] 🟠 **Shipped example is broken.** In `tempban`, the `# Shaded/Relocated library…` line is **inside** the `|` block
  scalar, so it becomes part of the JS. `#` isn't a JS comment → syntax error at runtime.
- [ ] 🟢 The `disabled-command` comment says "Any children are not parsed", but children are fully parsed and built; only
  registration is skipped.

### `command/component/CommandComponents.java` / `command/parser/CustomCommandParser.java`

- [x] 🟢 No validation of command/section names (spaces, `:`, uppercase).
- [x] 🟢 No detection of duplicate child names (e.g. `literal:x` next to `argument:x`) — Brigadier merges them silently.

### `Main.java`

- [x] 🟢 `onDisable` → `saveCooldowns` NPEs if `cooldownStorage` was never set
  (see [CustomCommandRegistry](#commandregistrycustomcommandregistryjava)).
- [x] 🟢 🔍 The repeating update check depends on OnteyAPI's scheduler being Folia-aware.

---

## Cross-module patterns

These root causes are behind several findings above; fixing them once resolves multiple items.

1. **Shared mutable state without Folia safety** — module-level `HashMap`s in `CommandData`, `BossBarExecution` and the
   registry lists.
2. **Reload merges Brigadier nodes instead of replacing them** — causes the stale `literals`, stale requirements, stale
   help entries and stale aliases.
3. **Late or all-or-nothing validation** — config errors surface lazily at runtime, or as exceptions that abort the
   whole registration, instead of being checked per command at load time.

# Fixing cooldownless

Your identity-hash result is the expected outcome of this bug. On reload, /ccmd is never actually replaced, so parts of
it keep pointing at the CommandSection objects from before the reload. I checked Brigadier 1.3.11's CommandNode#addChild
source to confirm how the merge behaves.

What's wrong

1. Each command node holds its own CommandSection.
   In CommandSection#createCommand (CommandSection.java:277-279), the Brigadier Command lambda captures this.
   So checkAndSetCooldown always runs against the section object the node was built from.
   A reload builds new CommandSection objects and new nodes for them.

2. /ccmd is built from a snapshot of the commands. When new CustomCommandCommand () runs, three things copy the registry
   at that moment:

3. A reload merges the new /ccmd into the old one.

- unregisterCommands (CustomCommandRegistry.java:162-200) only removes the custom commands' own names from the vanilla
  root. custom-command, ccmd and their namespaced forms stay.
- registerCustomCommands then calls rootNode.addChild (new CustomCommandCommand ()...) (:108). A node with that name
  already exists, so addChild merges instead of inserting.
- The merge only copies over the command (if the new node has one) and adds the grandchildren recursively. It never
  updates redirect, the redirect modifier or requirement.
- The new run node has no command and no children, so nothing from it is merged at all. The old run keeps redirecting to
  the copy taken at server start.

The result after a reload:

- /ccmd cooldownless run foo runs the old foo node, which captures the old CommandSection.
- The redirect modifier calls findSection (CustomCommandRegistry.getRegisteredCommands (), …), which returns the new
  foo. That's the object your setLastExecutionTime log sees.
- The cooldownless entry and the cooldown check end up on different objects, each with its own lastExecutionTimes map.

Why this is more general than cooldownless: the help and command subtrees go stale the same way.
Merging updates executes for commands that still exist and adds new ones.
But removed or renamed commands stay under /ccmd help and /ccmd command, and changed permission values on existing
entries are ignored because requires isn't merged.

A second, hidden problem: line 108 adds the plugin command without unwrapNode, unlike the custom commands at lines
98–103.
Right now this never matters, because the merge throws the new top node away.
Once you fix the merge, the raw API nodes (Arg.itemArg, playerProfilesArg, …) would be inserted directly into the
vanilla dispatcher.

What to change

A. Replace /ccmd instead of merging it, in the useNMS branch of registerCustomCommands, just before line 108:

1. Remove every name the plugin command is registered under from vanillaRoot with removeCommand:
   custom-command, <namespace>:custom-command, ccmd and <namespace>:ccmd. I haven't checked how the Ontey API registers
   the ccmd alias, so print vanillaRoot.getChildren () names once to confirm the exact set.
2. Build CustomCommandCommand once, pass its root through unwrapNode, and add it. Then add PaperBrigadier.copyLiteral
   copies for the namespaced name and each alias, the same way lines 99–103 do for custom commands.
3. Don't put the removal in unregisterCommands. /ccmd unregister calls it on its own, and that would delete /ccmd,
   leaving no way to run /ccmd register.

After A, the new toLiteral () snapshot is taken after the new commands are registered, so it's current. When the
redirect target is unwrapped, it reuses the cached nodes that /foo itself uses (unwrappedCached from line 98). The
redirect, the modifier's findSection and normal /foo all then use the same CommandSection objects. This also fixes the
stale help and command trees.

B. The two cooldown fixes we agreed on:

1. plugincommand/Util.java:110: in findSection, return the result of the recursive findSection (cur.children (),
   nodeNames, index + 1) call instead of throwing it away.
2. CommandSection#checkAndSetCooldown: if lastExecutionTime is a CooldownlessExecutionTime, store
   lastExecutionTime.createNext () and return without calling setLastExecutionTimeToNow. That puts back the old
   cooldown, which carries on counting down from where it would have been. Leave the normal path as it is.
3. CustomCommandCommand.java:408, the "no previous cooldown" case: have the supplier return an already-expired time,
   ExecutionTime.basic (section.values ().cooldown (), 0L), instead of basic (cooldown). The player is then left with no
   cooldown afterwards, and createNext () and serialize () still get a non-null value.

---

# Re-audit — working tree on top of `4fae3bf` (2026-11-27)

> **Scope:** the full current working tree (≈6.3k LOC, staged and unstaged changes, including the applied stash:
> `text/`, `toast/`, `api/`). Same criteria and legend as the first audit. The IDE reports no compile errors in the main
> changed files.
>
> **Checked against sources (read-only):** Paper internals in the local `paper26.3` checkout, OnteyAPI behavior in the
> local OnteyAPI `2.3` checkout, and `ToastPack` in the local `ccmd-toast` checkout.
>
> Findings only — no code was changed. Status symbols: ✅ fixed · ⚠️ partly fixed · ❌ not fixed.

## Top findings

1. 🔴 A restart with an active **player** cooldown registers **no custom commands** (NPE during bootstrap) —
   `CooldownOwner` / `CooldownManager`
2. 🔴 After `/ccmd reload`, all commands merge into one `/customcommand:` node → **permission bypass** for child
   sections, and `/customcommand:<name>` is gone — `registry/Util`
3. 🔴 Each JS requirement/execution/suggestion shares one GraalJS `Context` that is used **concurrently** (Paper's async
   command-tree threads + main thread; Folia regions) — JS components
4. 🔴 `/ccmd reload` and `/ccmd unregister` save cooldowns **after** clearing the command list → runtime cooldowns are
   lost and the last shutdown's come back — `CustomCommandRegistry`
5. 🔴 `enabled: false` is still ignored on every second nesting level — `CustomCommandParser`
6. 🔴 Map-form list suggestions are still rejected (the deserializer still reads `"integer"`) — `SuggestionEntry`

## Status of the items marked as fixed

| Item from the first audit                                                                            | Status | Note                                                                                                                                                                  |
|------------------------------------------------------------------------------------------------------|--------|-----------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| Block cooldowns can't be deserialized                                                                | ✅     |                                                                                                                                                                       |
| Per-entry error handling in `loadCooldowns`                                                          | ⚠️     | Only `IllegalArgumentException` is caught; the bootstrap NPE escapes (Top 1).                                                                                         |
| Cooldowns never re-loaded after reload                                                               | ❌     | Loading works, but the save before it writes nothing (Top 4).                                                                                                         |
| One build failure aborts all registration                                                            | ✅     | `loadCooldowns()` and a broken `cooldowns.yml`/`config.yml` can still abort all of it (below).                                                                        |
| Only `ParseException` caught per command                                                             | ✅     |                                                                                                                                                                       |
| Deleted/disabled commands executable after reload                                                    | ✅     | The vanilla root now uses `removeCommand`.                                                                                                                            |
| Aliases lost/stale after reload                                                                      | ⚠️     | Aliases are fine; namespaced labels are broken (Top 2).                                                                                                               |
| Static `rootNode` never cleared                                                                      | ✅     | Functionally fixed; old nodes stay referenced (🟢 below).                                                                                                             |
| `cooldownStorage` replaced by an unloaded `YamlFile`                                                 | ✅     |                                                                                                                                                                       |
| `copyResource` stream not closed                                                                     | ✅     |                                                                                                                                                                       |
| `enabled` ignored for child sections                                                                 | ⚠️     | Only every second level (Top 5).                                                                                                                                      |
| `parseExecution` runs on every execution                                                             | ✅     | Reference **suggestions** still read their file per request (🟢 below).                                                                                               |
| `consoleOnly` and RCON                                                                               | ✅     |                                                                                                                                                                       |
| Data keyed by structurally-equal records                                                             | ✅     | State now lives in `CommandSection`, but its new `equals`/`hashCode` are broken (🟠 below); `CommandData` is dead but still read by `/ccmd cooldowns`.                |
| Folia: `CommandData` `HashMap`s                                                                      | ✅     | `ConcurrentHashMap`.                                                                                                                                                  |
| Map never cleared (cooldowns reset on reload)                                                        | ⚠️     | Same root cause as Top 4.                                                                                                                                             |
| `cooldown != Cooldown.ZERO` identity check                                                           | ✅     |                                                                                                                                                                       |
| Disabled commands via `/ccmd cooldownless run`                                                       | ✅     | For roots; disabled depth-2 sections are still reachable (Top 5).                                                                                                     |
| `findSection` broken                                                                                 | ✅     |                                                                                                                                                                       |
| Position-based input slicing                                                                         | ⚠️     | Cooldownless uses the context now, but the modifier returns the parse-time source (🟠 below); `commandsCommand` still slices (🟢 below).                              |
| Stale `help`/`command`/`cooldownless` subtrees                                                       | ⚠️     | Fixed for `/ccmd reload`; they come back after `/minecraft:reload`, and `/ccmd` is unwrapped twice (🟠 below).                                                        |
| `@AutoRegistered` + manual registration                                                              | ✅     |                                                                                                                                                                       |
| "Cooldownless" run starts a cooldown                                                                 | ✅     |                                                                                                                                                                       |
| Version comparison                                                                                   | ✅     | Equality only, as you noted.                                                                                                                                          |
| No HTTP timeouts                                                                                     | ⚠️     | Connect timeout only; no read timeout, and the download has neither (🟢 below).                                                                                       |
| `onJoin` uses `isOp()`                                                                               | ✅     |                                                                                                                                                                       |
| Boss bar: tracking map, default `stay-ticks`, retired callback, Folia map, shared tracking, messages | ✅     | Remaining edge cases in 🟢 below.                                                                                                                                     |
| Privilege escalation to console                                                                      | ✅     | In `CommandExecution`; `MessageExecution` still falls back to the console (🟢 below).                                                                                 |
| Folia: `CommandExecution` threads                                                                    | ⚠️     | Player senders still run on the global region (🟠 below, answers your note).                                                                                          |
| PlaceholderAPI for `run-as-console`                                                                  | ✅     | Broadcast now uses the invoker for every player (🟢 below).                                                                                                           |
| Error hints reference `player`                                                                       | ✅     |                                                                                                                                                                       |
| New `Context` per call                                                                               | ⚠️     | Replaced by one shared `Context` per object, which is not thread-safe (Top 3).                                                                                        |
| `playerWithName` prefix matching                                                                     | ✅     |                                                                                                                                                                       |
| `Scanner` leak / `mkdir`                                                                             | ✅     |                                                                                                                                                                       |
| Map-form suggestions can't be parsed                                                                 | ❌     | `SuggestionEntry.java:18` still reads `"integer"`; only the serializers were changed (Top 6).                                                                         |
| Null tooltips                                                                                        | ✅     |                                                                                                                                                                       |
| `ListSuggestion` stream / `dynamic`                                                                  | ✅     |                                                                                                                                                                       |
| MiniPlaceholders classes not visible                                                                 | ✅     |                                                                                                                                                                       |
| Title durations re-parsed                                                                            | ✅     |                                                                                                                                                                       |
| Broken `examples.yml` JS comment                                                                     | ✅     |                                                                                                                                                                       |
| No name validation                                                                                   | ❌     | `checkCommandName` exists but is never called.                                                                                                                        |
| Literal/argument pairs with the same name                                                            | ✅     |                                                                                                                                                                       |
| `onDisable` NPE                                                                                      | ⚠️     | Still reachable when the `commands` folder can't be created: `cooldownStorage` and `config` stay `null`, so `saveCooldowns()` and `ToastPackManager.isEnabled()` NPE. |
| Update check scheduler on Folia                                                                      | ✅     | Global region scheduler.                                                                                                                                              |

## The "Fixing cooldownless" plan

- **A (replace `/ccmd` instead of merging it):** implemented in `registerCommandsNMS`, with two new problems. The
  namespaced copies are built from `rootNode.getName()` (Top 2), and the `/ccmd` node is unwrapped twice (🟠 below). The
  removal correctly stays out of `unregisterCommands`.
- **B.1 (`findSection` recursion):** done.
- **B.2 (restore the old time after a cooldownless run):** done through `setLastExecutionTimeToNext` → `createNext()`.
- **B.3 (expired time instead of `null`):** replaced by a nullable supplier; same effect, no cooldown is left after the
  run.
- After `/ccmd reload`, the redirect, `findSection` and normal `/foo` now share the same `CommandSection` objects. That
  breaks again after `/minecraft:reload` (🟠 below).

## Answers to your notes

- **"Map never cleared" — maybe save to the cooldown file on reload:** that's already what `unregisterCommands` +
  `registerCommands` do, but the save runs after `loadedCommands.clear()`, so nothing is written (Top 4). Saving before
  the clear is enough. If you'd rather avoid the file round trip on reload, you could hand the in-memory times over by
  `section.path()`.
- **Folia, `CommandExecution`:** `BlockCommandSender` isn't the only case. When the executor is a player, the default
  branch runs the commands on the global region (`CommandExecution.java:62`); they have to go through
  `player.getScheduler()`, like your broadcast branch. Console/RCON on the global region and blocks on their own region
  are right. And yes: on Folia, a command that touches entities or blocks owned by another region (distant `/tp`,
  `/setblock` far away, selectors matching entities elsewhere) throws or is refused no matter which thread you dispatch
  it from. The plugin can't fix that, only document it. 🔍 which vanilla commands Folia patches to schedule themselves.

## New findings by file

### `cooldown/owner/CooldownOwner.java` + `cooldown/CooldownManager.java`

- [x] 🔴 **Startup registers no custom commands after a restart with player cooldowns.** `loadCooldowns()` now runs
  inside `registerCommands` during **bootstrap** (`CustomCommandRegistry.java:101`), where `Bukkit.getServer()` is still
  `null`. `deserialize` for a `player` entry calls `Bukkit.getOfflinePlayer(uuid)` (`CooldownOwner.java:56`) → NPE. The
  per-entry `catch` only handles `IllegalArgumentException` (`CooldownManager.java:124`), so the NPE reaches the outer
  `catch` in `registerCommands` and `registerCommandsPaper(...)` (line 107) never runs. Repro: put a player on cooldown,
  restart → no custom command exists until `/ccmd reload`.
- [ ] 🟢 The per-entry warning (`CooldownManager.java:125`) doesn't include the exception message, so you can't tell
  which entry or field was bad.

### `command/registry/CustomCommandRegistry.java`

- [ ] 🔴 **Reload and unregister drop all in-memory cooldowns.** `unregisterCommands` clears `loadedCommands` (line 235)
  and only then calls `saveCooldowns()` (line 238), which iterates `getLoadedCommands()` — now empty. The file keeps the
  state from the last shutdown, and `registerCommands` loads exactly that back. After `/ccmd reload`, cooldowns started
  since the last restart are gone (bypass), and the shutdown-time `continuing` entries start counting down again
  (players are put back on cooldowns they already served; every reload re-applies them). `/ccmd unregister` followed by
  a shutdown loses them the same way.
- [ ] 🟠 **Unregister deletes other plugins' and vanilla commands.** The removal set (lines 211-219) holds the name and
  every alias of **every loaded** command, including `enabled: false` ones and aliases Paper refused at startup (Paper
  skips an alias whose label is already taken). Repro: a disabled custom command named `spawn`, or an alias `spawn` →
  `/ccmd reload` removes EssentialsX's `/spawn` until restart.
- [ ] 🟠 **`/ccmd register` while commands are registered merges into the live tree.** `registerCommands(null, true)`
  doesn't unregister first. The static `rootNode` and the dispatcher still hold the old nodes, so `addChild` merges: the
  old requirements (old permissions) and old children stay, only the executors are swapped. `loadCooldowns()` then
  replaces the in-memory cooldowns with the file's.
- [ ] 🟠 **A broken `cooldowns.yml` or `config.yml` disables every command.** `InvalidConfigException` extends
  `IOException`, so a YAML syntax error becomes `IllegalStateException("Couldn't load …")` (lines 276, 283, 290) without
  its cause, which aborts `registerCommands` before anything is registered. The saved stack trace doesn't contain the
  YAML error.
- [x] 🟢 `rootNode.getChildren().clear()` (line 236) only clears Brigadier's `children` map; `literals` keeps the old
  nodes, and with them their sections and JS contexts, alive.
- [x] 🟢 `reloadCommands()` sends the command tree twice: `registerCommands(null, true)` already calls `resendCommands()`
  (line 105), then line 187 does it again.
- [ ] 🟢 The comment at line 131 says the COMMANDS handler is "only called on the first start". It also runs on every
  `/minecraft:reload` (relevant to the `/ccmd` finding below).

### `command/registry/Util.java`

- [x] 🔴 **Namespaced labels are built from the root's name.** `registerWithNamespace` uses
  `pluginMeta.namespace() + ":" + rootNode.getName()` (line 183). `RootCommandNode.getName()` is `""`, so every command,
  every alias and `/ccmd` register the same literal `customcommand:`, and Brigadier merges them. The merged node keeps
  the **first** command's requirement, gets the **last** executor and the children of **all** commands. A child section
  without its own `permission` is normally protected by its root's permission; through `/customcommand: <child> …` only
  the first command's requirement applies. If that first command has no permission, any player can run those child
  sections of every other command. `/customcommand:<name>` itself no longer exists after a reload, which breaks
  functions and datapacks that use namespaced labels.
- [ ] 🟠 **`/ccmd` is unwrapped twice on reload.** `registerCommandsNMS` passes `unwrapNode(ccmd.build().root())`
  (`CustomCommandRegistry.java:161`) to `registerWithNamespace`, which unwraps it again (line 182). Paper's
  `WrappedArgumentCommandNode` hands the **NMS** type to `super`, so the second pass rebuilds Paper-typed argument nodes
  as plain NMS argument nodes. After `/ccmd reload`: `/ccmd feature toast advancement x diamond` fails
  (`getArgument("icon", ItemStack.class)` receives an `ItemInput`), and `/ccmd cooldownless run message Steve hi` gives
  `message.js` an NMS `EntitySelector` instead of a resolver (the second pass also deep-copies the redirect target).
  Primitive arguments and cooldown state are unaffected; the command lambdas are shared.

### `command/parser/CustomCommandParser.java`

- [ ] 🔴 **`enabled: false` only works on every second level.** `parseChildren` checks it (line 92), but the loop in
  `parseCommandSection` (lines 45-68) builds a section's direct children without the check. Sections at depth 2, 4, …
  (e.g. `hello → literal:a → literal:b` with `enabled: false` on `b`) are still registered, executable, and reachable
  through `/ccmd cooldownless run`.
- [x] 🟠 The root `CustomCommand` is never `freeze()`d (only sections are, line 70), so its children list stays mutable
  and `CustomCommand.hashCode()` always throws (next section).

### `command/CommandSection.java` + `command/CustomCommand.java`

- [ ] 🟠 **`equals`/`hashCode` can't work.** `CustomCommand.hashCode()` hashes `root`, which is `this` → infinite
  recursion once frozen; until then it throws `UnsupportedOperationException`, and the root is never frozen. Section
  hashes also recurse through `parent` ↔ `children`. `equals` between two distinct but equal trees (e.g. the old and new
  version of an unchanged command after a reload) recurses through `root`/`parent` until a `StackOverflowError`.
  Concrete trigger: `/ccmd cooldowns` (below). These objects carry mutable cooldown state, so identity equality fits
  them better.
- [ ] 🟢 Unused API: `playerSectionData`, `ignoreNextCooldown`, `ignoreCooldowns`, `computePlayerData` and
  `shortPathComponent`; `checkAndSetCooldown` never consults `PlayerSectionData`. The Lombok getter also exposes the
  internal `lastExecutionTimes` map.

### JS components —
`Javascript{Execution,ReferenceExecution,Requirement,ReferenceRequirement,Suggestion,ReferenceSuggestion}`,
`ExecutionJavascriptUtil`, `RequirementJavascriptUtil`, `suggestion/Util`

- [ ] 🔴 **Shared, non-thread-safe `Context`.** Each object creates one `Context` (the `createPlainJavascript()` field),
  and every call does `addVariable(...)` and `eval(...)` on it; OnteyAPI's `Javascript` doesn't lock. GraalJS forbids
  concurrent access to a JS context. Requirements run on the main thread (parsing, tab completion) **and** on Paper's
  2-thread "Async Command Builder" pool (every join, every `updateCommands()`, your resend after a reload). So on plain
  Paper, two tree builds at once, or a build plus a command, enter the same context →
  `IllegalStateException: Multi threaded access requested …` → that player gets no command tree. When the calls
  interleave without overlapping, one thread's `sender`/`source` bindings are used by the other → the requirement is
  evaluated for the wrong player. On Folia the same applies to executions and suggestions across regions. A lock has to
  span the bindings and the `eval`, or each thread needs its own context.
- [ ] 🟠 **Script state persists between runs.** Re-evaluating the same code in the same context makes top-level `let`/
  `const`/`class` declarations fail from the second evaluation on (`SyntaxError: … already been declared`). For example,
  `const Duration = Java.type("java.time.Duration"); () => …` works once, then every run or requirement check errors.
  Top-level `var`s and the last `ctx`/`sender` also stay alive between runs.
- [ ] 🟢 The contexts are never closed: every `/ccmd reload` leaks all JS contexts of the previous parse, each with its
  own engine.
- [ ] 🟢 `JavascriptReferenceSuggestion` still reads its file on every tab completion (line 35) and only reports a
  missing file at runtime.

### `command/suggestion/entry/SuggestionEntry.java`

- [x] 🔴 **Map-form entries are still rejected.** `deserialize(Map)` reads `map.get("integer")` (line 18), while both
  serializers now write `value`. `list: [{value: "a", tooltip: "b"}]` → `null` → "Suggestions list contains invalid
  suggestions" → the whole command fails to parse.

### `plugincommand/CustomCommandCommand.java` + `plugincommand/Util.java`-

- [ ] 🟠 **`/ccmd cooldowns` errors whenever a root command has a cooldown.** `getCooldowns()` puts the root
  `CustomCommand` into a `HashMap` (`Util.java:138`) → `hashCode()` throws. Even without that, it only prints root
  names: `addCooldownsRecursively` doesn't recurse, so child-section cooldowns never appear, and the per-owner times
  come from the now always-empty `CommandData` (`CustomCommandCommand.java:358`).
- [x] 🟠 **The cooldownless modifier discards `/execute` changes.** It returns `prevCtx.getSource()` (line 415), the
  parse-time source of the child context, instead of the current `ctx.getSource()`.
  `/execute as @a at @s run ccmd cooldownless run X` runs X once per player, but each time as the original sender at the
  original position (executions that target the executor go to the console).
- [ ] 🟠 **`/minecraft:reload` brings back the startup `/ccmd`.** OnteyAPI's `CommandRegistry` re-registers the node it
  built in `onEnable` on every COMMANDS event, and Paper's `unwrappedCached` returns the original NMS tree. After
  `/ccmd reload` + `/minecraft:reload`, `/ccmd help` and `/ccmd command` show the startup lists again, and
  `cooldownless run X` runs the **startup** version of X (old requirements, deleted commands included) while
  `findSection` uses the current one. That's the identity split from your notes again.
- [x] 🟢 `commandsCommand` still slices `ctx.getInput()` (lines 152-157), so `/execute … run ccmd commands with …`
  garbles the selection; the greedy `selection` argument already holds it.
- [ ] 🟢 Permissions: `register` and `feature` aren't declared in `paper-plugin.yml` (neither is `ccmd.admin` from
  `CommandExecution`), so they default to op, and granting `ccmd.command.custom-command` doesn't include them. An admin
  can `/ccmd unregister` but not `/ccmd register`.
- [ ] 🟢 `cutCooldownlessPrefix` and `CommandData` are now dead code.

### `command/execution/CommandExecution.java`

- [ ] 🟠 **Folia: player senders run on the global region** (line 62); see "Answers to your notes".
- [ ] 🟠 **`function`, `return` and `debug function` can't be run.** `dispatcher.execute(...)` (line 81) runs Brigadier
  directly. These vanilla commands implement `CustomCommandExecutor.CommandAdapter`, whose `run(CommandContext)` throws
  `UnsupportedOperationException("This function should not run")`; they only work through the server's execution
  pipeline (`Commands#performPrefixedCommand`). The exception isn't a `CommandSyntaxException`, so it escapes
  `handleCommandExceptions` and skips the remaining commands of that execution.
- [ ] 🟢 On Paper too, the commands now run a tick later (scheduler), so `execute store result` and command-block chains
  get `1` before anything has run.
- [ ] 🟢 Broadcast resolves placeholders with the **invoker** for every player (previously each player's own), and not at
  all when the console triggers it.
- [ ] 🟢 A leading `/` isn't stripped (`"/say hi"` → unknown command). For non-admin senders the log says "see below",
  but the error is only sent to the sender.

### `format/Formatter.java`

- [ ] 🟠 **MiniMessage injection through PlaceholderAPI.** PAPI placeholders are replaced in the raw string before
  MiniMessage parses it (lines 17-18, 32-33), so placeholder *values* are parsed as tags. Player-controlled values, such
  as an item-name placeholder (anvil-renamed to `<click:run_command:'/op me'>…`) or a free-form nickname, can inject
  click/hover events into broadcasts that then run as whoever clicks. Resolving PAPI through a tag resolver, or escaping
  each value, avoids it. PAPI's legacy `§`/`&` colours also aren't converted (cosmetic).

### `command/execution/BossBarExecution.java` + `MessageExecution.java`

- [ ] 🟢 Permanent bars (`-1`) keep their map entry forever: after a relog the player can't get that bar again until a
  reload, and after a reload a second bar can stack on still-showing old ones.
- [ ] 🟢 `stay-ticks: 0`, or any negative value other than `-1`, makes `runDelayed` throw after the bar is shown (the bar
  gets stuck).
- [ ] 🟢 `MessageExecution` still sends the message to the console when the executor is `null` (command blocks,
  functions), the counterpart of the fixed `CommandExecution` item.

### `updater/Updater.java` + `Update.java`

- [ ] 🟢 Only `setConnectTimeout` is set (line 55); a stalled response still blocks a common-pool thread indefinitely.
  The download has no timeouts at all.
- [ ] 🟢 The `Updater.latest == null` guard (line 40) means a release published after the first detection isn't offered
  until a restart.

### `toast/ToastPackManager.java`, `toast/ToastPackListener.java`, `CustomCommandBootstrapper.java`

Audited because it's wired into `onEnable`; skip this section if it's still WIP.

- [x] 🟠 **The pack URL is `http://localhost:<port>/pack.zip`** (line 50). Clients resolve `localhost` to their own
  machine, so only a client running on the server host can download the pack. `requestBuilder(url)` also defaults to
  `required = true`, so every remote player gets a required-pack prompt for an unreachable URL: declining disconnects
  them, and accepting just fails the download.
- [ ] 🟠 🔍 `future.join()` (`ToastPackListener.java:28`) has no timeout. A client that never reports a terminal pack
  status, or disconnects without the callback firing (unverified, e.g. for Geyser/Floodgate players), blocks that
  connection's configuration thread indefinitely.
- [ ] 🟠 **`ToastPack.build(...)` can disable the plugin.** It runs on the main thread in `onEnable`
  (`ToastPackManager.java:44`) and, on the first start per Minecraft version, downloads the vanilla client jar
  synchronously, which blocks startup. Any failure (offline, a non-200 response, a SHA-1 mismatch, a version missing
  from Mojang's manifest) is thrown out of `onEnable` and Paper disables the plugin; commands that schedule work
  (command executions, boss bars) fail afterwards.
- [ ] 🟢 The HTTP handler never closes the exchange (lines 66-69), so each download leaks a connection. The server also
  binds all interfaces and serves requests one at a time on its dispatcher thread.
- [ ] 🟢 `toast.provider` is ignored: `selectToastProvider()` always returns the advanced provider
  (`CustomCommandBootstrapper.java:36`), though the default config says `default` and self-hosting is off.
- [ ] 🟢 `isEnabled()` reads the live config, but the server is only started in `onEnable`. Enabling `self-host` +
  `/ccmd reload` → `IllegalStateException` on every join.

### Folia, cross-cutting

- [ ] 🟢 🔍 Broadcast executions format and show content for players owned by other regions from the invoking region's
  thread (PAPI expansions, `showBossBar`). Sending packets is fine; PAPI expansions and Paper's boss-bar bookkeeping
  aren't guaranteed to be.

### Build / repo

- [ ] 🟢 `settings.gradle:3` includes `ccmd-toast` by an absolute local path, so the project can't be built anywhere else
  (CI, JitPack, contributors).
- [x] 🟢 `build.gradle` says `2.4.4`, `paper-plugin.yml` says `2.4.5`: the jar is named 2.4.4 but reports 2.4.5.
- [x] 🟢 `temp-logging-output.txt` is staged for commit.
- [x] 🟢 `text/` is unwired scaffolding; `CommandTag.messageTag(...)` is probably meant to be `commandTag`.

## Still open from the first audit

Unchanged unless noted:

- `cleanupSections` leaves empty sections and re-walks the tree; cooldowns are effectively only saved in `onDisable`.
- No conflict check on raw `addChild` (also: an alias that matches another command's name merges into it on reload,
  while Paper refuses it at startup).
- Cooldown consumed before execution; cooldowns on non-executing sections ignored; requirement predicates can throw.
- `TemporaryCooldownless` still persists an absolute `basic` time inside `continuing`-style data.
- `result.get(0)` ignores channels; the "could not check for updates" error still repeats every 5 minutes (the "update
  available" spam is fixed).
- No checksum; `fileName`/`downloadURL` used verbatim; concurrent downloads.
- The first failing sub-command aborts the rest; the `ClassCastException` catch is too broad.
- `DurationUtil` silent misparsing and overflow.
- Stale subtitle.
- The `examples.yml` comment "Any children are not parsed".
- (Folia `reloadCommands` is resolved: reload, register and unregister are refused on Folia.)