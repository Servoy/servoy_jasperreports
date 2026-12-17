# AGENTS.md - Servoy JasperReports Plugin Repository

This Git repository contains the **Servoy JasperReports plugin** (`servoy_jasperreports`): a Servoy
client + server plugin that compiles, fills, exports and previews JasperReports reports from
Servoy solutions. It is an Eclipse Java project built with Maven (m2e, no OSGi/Tycho), with JUnit 5 + JaCoCo.
Java 21 source/target.

---

## 1. Repository Structure

| Path | Purpose |
|------|---------|
| `src/main/java/com/servoy/plugins/jasperreports/` | All plugin sources (+ `servoy-extension.xml` scripting docs, images) |
| `src/main/resources/META-INF/services/` | `com.servoy.j2db.plugins.IPlugin` (client + server plugin classes) |
| `src/main/assembly/zip.xml` | Assembly of the installable plugin zip (`servoy_jasperreports.jar` + `servoy_jasperreports/*`, same layout as the released zips; unzip into `application_server/plugins/`) |
| `src/test/java/` | JUnit 5 + Mockito tests |
| `pom.xml`, `mvnw`, `mvnw.cmd` | Maven build and wrapper (Servoy and JasperReports come from Maven, no jars in git) |
| `.github/workflows/maven.yml` | CI: build, JaCoCo summary, upload to Jenkins coverage job, nightly prerelease |
| `packages/` | Sample reports and Servoy sample packages |
| `target/`, `bin/` | Generated output, never edit |

Key classes: `JasperReportsPlugin` (client plugin), `JasperReportsServer` (server plugin, RMI
service `servoy.IJasperReportService`), `JasperReportsProvider` (scripting API
`plugins.jasperReports`), `JasperReportRunner` (compile/fill/export). The plugin only runs in the NG
and headless client: there is no Swing/Smart Client UI any more (no viewer window, bean or printing);
VIEW/PRINT produce a PDF. See `.opencode/sdd/project-context.md` for the full class table and gotchas.

---

## 2. Relationship to Other Repositories

This repo is built against the `servoy_shared`, `servoy_smart_client` and rhino artifacts from the
Servoy Maven repository (`https://developer.servoy.com/mvn_repository/`, scope `provided`, version
property `servoy.version` in `pom.xml`). It does not depend on the other Servoy repos at source level. Changes to public
Servoy plugin APIs (`IClientPlugin`, `IServerPlugin`, `IScriptable`, ...) live in `servoy-client`.

---

## 3. Build & Verify

- **Compile check (preferred during development):** the Eclipse JDT builder, via
  `tools["eclipse-ide"].getCompilationErrors(...)`.
- **Maven build:** `./mvnw -B package` (Windows: `mvnw.cmd`). Compiles, runs the tests, writes the
  JaCoCo report to `target/site/jacoco/jacoco.xml` and builds the installable plugin
  `target/servoy_jasperreports.zip`. Use `-DskipTests` or `-Djacoco.skip=true` for a subset.
- **Tests:** JUnit 5 + Mockito in `src/test/java` (same package as the class under test; the build runs
  every class that has `@Test` methods, whatever its name; no reflection unless nothing else reaches the
  member, see `## Testing` in `.opencode/sdd/project-context.md`). Run a
  single class with `./mvnw -B test -Dtest=ClassName -Djacoco.skip=true`. Classes that need a real
  Servoy runtime are not unit-testable; verify those manually by installing the zip in Servoy and
  running a report from `packages/`.
- **Coverage:** JaCoCo, the build fails below 90% line coverage. `python3 .github/scripts/jacoco-summary.py`
  prints a Markdown summary. CI uploads `jacoco.xml` to the Jenkins coverage job.
- **Java level:** 21. Dependency changes go in `pom.xml` only; the zip excludes jars that Servoy
  core or other Servoy plugins already ship (see `src/main/assembly/zip.xml`).
- **Encoding:** all files are UTF-8 (`project.build.sourceEncoding` and the Eclipse project setting).

---

## 4. Commit Message Convention

- Commits related to a Jira case must include the case number: `SVY-21276 short description`
- AI-assisted commits should end with `[ai]`: `SVY-21276 short description [ai]`
- Work directly on `master` and push there; no feature branches or pull requests for this repo.
  Check the GitHub Actions build (Linux) after the push, since some path behaviour differs from Windows.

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
`AGENTS.md`, `README.md`, `pom.xml`, `opencode.json`, `.opencode/**`, `.github/**`, `install.txt`, `upgrade.txt`.
Do not rewrite whole source files for small changes.

---

## 6. Post-Modification Compilation & Quick-Fix Loop

After modifying code or creating files with the Eclipse MCP tools:

1. **Check for errors:** `tools["eclipse-ide"].getCompilationErrors(...)` immediately.
2. **Review quick fixes:** look at the returned quick fixes for any error.
3. **Apply quick fixes:** if safe, apply with `tools["eclipse-ide"].executeQuickFix` (`markerId`, `proposalIndex`).
4. **Re-check** until the workspace is clean.

If you changed scripted API (a public method of `JasperReportsProvider` or a constants class), also update `src/main/java/com/servoy/plugins/jasperreports/servoy-extension.xml`.
If you changed a dependency in `pom.xml`, check `src/main/assembly/zip.xml` (the exclude list of
jars that Servoy already ships) and run `./mvnw -B package` to verify the zip contents.

---

## 7. Jira API

For anything Jira - reading, creating, updating, commenting on, linking, searching (JQL),
assigning or transitioning issues - load the **`servoy-jira`** skill (global opencode skill) and
follow its instructions. Always load the skill first rather than hand-rolling the REST calls.

---

## 8. Spec-Driven Development

The `/sdd <JIRA-KEY>` command (`.opencode/commands/sdd.md`) runs the SDD pipeline with the
`sdd-java-plain-next` skill (plain Java / Maven, current Java test rules). Its project context is `.opencode/sdd/project-context.md`; keep that
file current when the build, structure or conventions change.
