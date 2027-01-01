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

## 5. Eclipse MCP Tools

Eclipse MCP tool rules (Code Mode via `execute`, studying Java with the JDT tools, `eclipse-coder` for writes, compile and quick-fix loop, `eclipse-git` usage, build/log/console, running tests, navigation): `servoy-eclipse/opencode_instructions/eclipse-tools.md`, loaded via `/install-skills`; read it if it is not in your instructions. What follows is specific to this repo.

- The built-in `edit`/`write` are acceptable for files outside the Java source tree, such as `AGENTS.md`, `README.md`, `pom.xml`, `opencode.json`, `.opencode/**`, `.github/**`, `install.txt`, `upgrade.txt`.

---

## 6. Post-Modification Compilation & Quick-Fix Loop

After any code change, run the compile and quick-fix loop from the shared Eclipse MCP rules (see section 5).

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
`sdd-java-plain` skill (plain Java / Maven, current Java test rules). Its project context is `.opencode/sdd/project-context.md`; keep that
file current when the build, structure or conventions change.
