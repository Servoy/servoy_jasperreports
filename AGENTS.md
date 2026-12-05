# AGENTS.md - Servoy JasperReports Plugin Repository

This Git repository contains the **Servoy JasperReports plugin** (`servoy_jasperreports`): a Servoy
client + server plugin that compiles, fills, exports and previews JasperReports reports from
Servoy solutions. It is a plain Eclipse Java project (no OSGi/Tycho/Maven), built with Ant.
Java 8 source/target.

---

## 1. Repository Structure

| Path | Purpose |
|------|---------|
| `src/com/servoy/plugins/jasperreports/` | All plugin sources (+ `servoy-extension.xml` scripting docs, images) |
| `src/.../jasperreports/bean/` | Servoy bean (`JasperReportsServoyViewer` + BeanInfo), packaged separately |
| `lib/` | JasperReports 7.0.8 / javaflow / commons-io jars (compile time) |
| `servoy_lib/` | Servoy jars (`servoy_shared`, `servoy_smart_client`, rhino), compile time only |
| `resources/` | Files packaged into the plugin: `com.servoy.j2db.plugins.IPlugin`, properties, `configure.xml`, jnlp, `MANIFEST.MF` |
| `packages/` | Sample reports and Servoy sample packages |
| `build.xml` | Ant build (`plugin_new` is the default target) |
| `install/`, `build/`, `bin/` | Generated output, never edit |

Key classes: `JasperReportsPlugin` (client plugin), `JasperReportsServer` (server plugin, RMI
service `servoy.IJasperReportService`), `JasperReportsProvider` (scripting API
`plugins.jasperReports`), `JasperReportRunner` (compile/fill/export), `JasperReportsServoyViewer`
(bean). See `.opencode/sdd/project-context.md` for the full class table and gotchas.

---

## 2. Relationship to Other Repositories

This repo is built against Servoy jars copied into `servoy_lib/` (from the `servoy-client`
repository). It does not depend on the other Servoy repos at source level. Changes to public
Servoy plugin APIs (`IClientPlugin`, `IServerPlugin`, `IScriptable`, ...) live in `servoy-client`.

---

## 3. Build & Verify

- **Compile check (preferred during development):** the Eclipse JDT builder, via
  `tools["eclipse-ide"].getCompilationErrors(...)`.
- **Ant build:** `ant compile` (compile only), `ant` (full `plugin_new` package). `plugin_new` needs
  the property `jasper_project` pointing at a built JasperReports 7.x project
  (`ant -Djasper_project=C:/path/to/jasperreports-7.0.8`); see the comment above the target in `build.xml`.
- **Tests:** there are none. Verify manually by installing the plugin in Servoy and running a
  report from `packages/`.
- **Java level:** 1.8. No `var`, records, text blocks, `List.of`, etc.
- **Encoding:** sources are ISO-8859-1. Do not add non-ASCII characters (use `\uXXXX` escapes).

---

## 4. Commit Message Convention

- Commits related to a Jira case must include the case number: `SVY-21276 short description`
- AI-assisted commits should end with `[ai]`: `SVY-21276 short description [ai]`

---

## 5. Prioritize Eclipse MCP Tools Over Standard Tools

This is an Eclipse project. Prefer the Eclipse MCP tools so the Eclipse index, builder and
classpath stay in sync.

### Everything runs through Code Mode - READ THIS FIRST

The Eclipse MCP servers (`eclipse-coder`, `eclipse-ide`, `eclipse-git`, `eclipse-pde`,
`eclipse-runner`, `eclipse-context`) and the other MCP tools (`memory`, `time`) are exposed
**only through Code Mode**. There is **no direct top-level tool** for any of them.

- To call any Eclipse/MCP tool you MUST write JavaScript inside the **`execute`** tool and call it by
  its exact catalog `path`, using bracket notation: `await tools["eclipse-coder"].replaceString({ ... })`,
  `await tools["eclipse-ide"].getCompilationErrors({ ... })`, `await tools["eclipse-git"].gitStatus({ ... })`.
- **NEVER** call these as plain tools (e.g. `eclipse-coder_replaceString`) or with other namespaces
  (`tools.eclipse_ide...`). Those do not exist; fix the call by wrapping it in `execute` with the
  bracket form instead of falling back to the built-in `edit`/`write`.
- The catalog is **partial**. If a tool is not shown, find it with `search(...)` **inside** an
  `execute` script, then call it by the returned `path`. Do not guess tool names.

**The only tools called directly (not through Code Mode):** `read`, `grep`, `glob`, `shell`.

**Java source files in the `servoy_jasperreports` Eclipse project MUST be edited through the
`eclipse-coder` tools**, not the built-in `edit`/`write` (they write behind Eclipse's back and
desync the editor, JDT model and undo history).

- **Reading:** `tools["eclipse-ide"].readProjectResource` (plus `getSource`, `getFilteredSource`,
  `getMethodSource`, `getClassOutline`).
- **Writing/creating:** `tools["eclipse-coder"].createFile` or `replaceFileContent`.
- **Editing:** `tools["eclipse-coder"].applyPatch`, `insertIntoFile`, `replaceString`,
  `applyTextEdits`, `deleteLinesInFile`.
- **Searching:** `tools["eclipse-ide"].fileSearch`, `fileSearchRegExp`, `findFiles`, `searchTypes`,
  `searchMethods`, `findReferences`, `getMethodCallHierarchy`, `getTypeHierarchy`.
- **Git:** `tools["eclipse-git"]` (`gitStatus`, `gitDiff`, `gitCommit`, ...).

The built-in `edit`/`write` are acceptable only for files outside the Java source tree, such as
`AGENTS.md`, `README.md`, `build.xml`, `opencode.json`, `.opencode/**`, `install.txt`, `upgrade.txt`.
The 25 source files are ISO-8859-1: when editing, make sure Eclipse keeps that encoding and do
not rewrite whole files.

---

## 6. Post-Modification Compilation & Quick-Fix Loop

After modifying code or creating files with the Eclipse MCP tools:

1. **Check for errors:** `tools["eclipse-ide"].getCompilationErrors(...)` immediately.
2. **Review quick fixes:** look at the returned quick fixes for any error.
3. **Apply quick fixes:** if safe, apply with `tools["eclipse-ide"].executeQuickFix` (`markerId`, `proposalIndex`).
4. **Re-check** until the workspace is clean.

If you changed scripted API (a public method of `JasperReportsProvider`, the bean or a
constants class), also update `src/com/servoy/plugins/jasperreports/servoy-extension.xml`.
If you changed a library in `lib/`, keep `.classpath`, `build.xml` (including the `delete` list of
`plugin_new`) and the docs in sync.

---

## 7. Jira API

For anything Jira - reading, creating, updating, commenting on, linking, searching (JQL),
assigning or transitioning issues - load the **`servoy-jira`** skill (global opencode skill) and
follow its instructions. Always load the skill first rather than hand-rolling the REST calls.

---

## 8. Spec-Driven Development

The `/sdd <JIRA-KEY>` command (`.opencode/commands/sdd.md`) runs the SDD pipeline with the
`sdd-java-eclipse` skill. Its project context is `.opencode/sdd/project-context.md`; keep that
file current when the build, structure or conventions change.
