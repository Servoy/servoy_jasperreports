# Project Context - Servoy JasperReports Plugin (servoy_jasperreports)

This project is the **Servoy JasperReports plugin**: a Servoy plugin that lets Servoy solutions
compile, fill, export and preview JasperReports reports. It is an Eclipse Java project (m2e) built
with **Maven** (`pom.xml`, Maven wrapper) into an installable Servoy plugin zip. It is NOT an OSGi
bundle (no MANIFEST/Require-Bundle, no Tycho).

## SDD variant

This repo uses the **sdd-java-plain-next** shared skill (plain Java / Maven pipeline, current Java test rules).

## Technology stack

| Aspect | Value |
|--------|-------|
| Java version | 21 (`maven.compiler.release`) |
| Build system | Maven (`./mvnw`, wrapper 3.9.9), packaging `jar` + `maven-assembly-plugin` zip |
| Project type | Eclipse Java project with m2e nature, output folder `target/classes` |
| Source encoding | UTF-8 (`project.build.sourceEncoding` and `.settings/org.eclipse.core.resources.prefs`) |
| JasperReports | 7.0.8 from Maven Central (`jasperreports-javaflow` replaces the standard core jar; `-pdf`, `-json`, `-excel-poi` + runtime extensions jaxen, jdt, groovy, barbecue, barcode4j, charts, functions) |
| Servoy dependencies | `servoy_shared`, `servoy_smart_client`, `org.eclipse.dltk.javascript.rhino` from `https://developer.servoy.com/mvn_repository/`, scope `provided`, version property `servoy.version` |
| Test framework | JUnit 5 + Mockito (mockito-junit-jupiter), surefire |
| Coverage | JaCoCo, report in `target/site/jacoco/jacoco.xml` (bound to the `test` phase), build fails below 90% line coverage |
| CI | `.github/workflows/maven.yml` (build, job summary via `.github/scripts/jacoco-summary.py`, upload to the Jenkins coverage job, nightly prerelease with the zip) |
| License | LGPL (Servoy BV header on every source file) |

## What the plugin is made of

One Java source tree: `src/main/java/com/servoy/plugins/jasperreports/`.

**Target clients: NG client and headless client only.** The Swing/Smart Client UI (JasperViewer
window, printing to a printer, the `jasperReportsServoyViewer` bean, `JR_SVY_VIEWER_DISPLAY_MODE`) was
removed. `OUTPUT_FORMAT.VIEW` and `PRINT` produce a PDF: shown in the browser in NG, written to the
output file in headless. The scripting properties `viewerTitle`, `viewerIconURL`,
`viewerExportFormats` and the output option keys `PRINTERNAME`/`SHOWPRINTDIALOG` are kept as deprecated
no-ops so old solutions do not break. Do not add Swing/AWT UI code.

**Paths use `/` everywhere.** `JasperReportsServer.adjustFile` and `JasperReportRunner.adjustFileUnix`
both turn `\` into `/` on every OS (Java accepts `/` on Windows); directory settings and `getReports`
results always use `/`.

| Class | Role |
|-------|------|
| `JasperReportsPlugin` | `IClientPlugin` (client side). Connects to the server service `servoy.IJasperReportService` via `application.getServerService(...)` |
| `JasperReportsServer` | `IJasperReportsService` + `IServerPlugin` (server side). Registers the RMI service `servoy.IJasperReportService`, holds settings (report directory, extra directories), runs/exports reports on the server |
| `IJasperReportsService` | Remote (RMI) interface of the server service, extends `IJasperReportRunner` |
| `IJasperReportRunner` / `JasperReportRunner` | Compiles, fills and exports reports (javaflow continuation-based subreport runner) |
| `JasperReportsProvider` | Scripting object exposed to Servoy as `plugins.jasperReports` (`IScriptable`, `IReturnedTypesProvider`). Largest class: `runReport`, `mergeJasperPrint`, file operations, directories. Export routing: headless writes the file, everything else goes through `handleWebClientExport` (browser) |
| `JasperReportsWebViewer` | Serves the exported bytes to the browser via `serveResource` + `showURL` (reflection on the client access) |
| `AbstractServoyDataSource`, `JRFoundSetDataSource`, `DatasetDataSource`, `JasperReportsDataSource` | JR data sources fed from Servoy foundsets / datasets / servers |
| `JasperReportsResourceLoader`, `JasperReportsI18NHandler`, `JasperReportsUtil`, `JSArgumentsUnwrap` | Resource lookup, i18n bridge, helpers, unwrapping of JS (Rhino) arguments |
| `OUTPUT_FORMAT`, `INPUT_TYPE`, `EXPORTER_PARAMETERS` | `IConstantsObject` constant holders exposed to Servoy scripting |
| `servoy-extension.xml` (next to the sources) | Generated scripting documentation (`servoydoc`) for the plugin and constants; shown in the Servoy Developer |

## Project layout

```
servoy_jasperreports/
  pom.xml, mvnw, mvnw.cmd, .mvn/        Maven build + wrapper
  src/main/java/                        Java sources (+ servoy-extension.xml, images next to them)
  src/main/resources/META-INF/services/com.servoy.j2db.plugins.IPlugin   client + server plugin classes
  src/main/assembly/zip.xml             layout of the installable plugin zip
  src/test/java/                        JUnit 5 + Mockito tests (same package as the class under test)
  packages/                             sample reports
  install.txt, upgrade.txt              legacy docs (not packaged)
  .github/                              workflow + jacoco-summary.py
  target/, bin/                         generated, git-ignored
```

## Build

| Command | Action |
|---------|--------|
| `./mvnw -B package` | compile, run tests, JaCoCo report, build `target/servoy_jasperreports-<version>.jar` and `target/servoy_jasperreports.zip` |
| `./mvnw -B test` | compile + tests + JaCoCo report |
| `./mvnw -B test -Dtest=ClassName -Djacoco.skip=true` | one test class |
| `python3 .github/scripts/jacoco-summary.py` | Markdown coverage summary from `target/site/jacoco/jacoco.xml` |

The zip contains `servoy_jasperreports.jar` (the plugin) and `servoy_jasperreports/*.jar` (runtime
dependencies) at its root, the same layout as the released zips; it is unzipped into
`application_server/plugins/`. Released zips are additionally **signed** (every jar carries
`SERVOYCL.SF/RSA`); the Maven build does not sign. It excludes the jars that Servoy
core or other Servoy plugins already ship (commons-*, jackson, log4j-api, slf4j, openpdf, poi,
metadata-extractor, ...) and the standard `jasperreports` core jar (the javaflow variant is used).
The exclude list lives in `src/main/assembly/zip.xml` and replaces the old Ant `delete` list.
After a JasperReports upgrade, run the build and check the zip contents against that list.

For day-to-day development use the Eclipse project (JDT builder via m2e) and the Eclipse MCP
tools; use `./mvnw` for the full build and the tests.

## Code conventions

- Follow the existing style of the neighbouring files: **tabs**, Allman-ish braces mixed with
  K&R in older files. Match the file you are editing, do not reformat whole files.
- Keep the LGPL / Servoy BV header on every source file.
- Java 21 language level, but keep the style of the surrounding code.
- Log through Servoy's `com.servoy.j2db.util.Debug` (`Debug.trace/log/error`), not `System.out`.
  (Some old code uses `System.err`; do not add more.)
- Source files are UTF-8.
- The scripting API is public surface for Servoy solutions. Do not change signatures of
  public methods of `JasperReportsProvider` or the constants classes without a
  deprecation path; update the matching entry in `servoy-extension.xml` when you add or change
  scripted API.
- Constants classes (`OUTPUT_FORMAT`, `INPUT_TYPE`, ...) extend `IConstantsObject`; values are
  part of the persisted solution API.
- Use try-with-resources for streams and JR resources.

## Testing

- **Framework:** JUnit 5 (`org.junit.jupiter`) + Mockito, in `src/test/java`, in the **same package**
  as the class under test (so package-private members are reachable). Name a test class after its class
  with the suffix `Test` (convention).
- **How the build finds a test:** surefire hands every class to JUnit (`<include>**/*.java</include>` in
  `pom.xml`), which runs the methods that carry `@Test` / `@ParameterizedTest`; the class name selects
  nothing. Do not add includes or excludes to the surefire configuration for a test. Helpers
  (`TestSupport`, `ServingClient`) carry no test annotation.
- **Reflection only as the last resort** (the SDD skill has the full rules): test through the public API,
  or make the member package-private (visibility only, with a comment) and call it from the test. Example:
  `JasperReportsProvider.getInsertPage` and `moveTableOfContents` are package-private for
  `JasperReportsProviderOptionsTest`. Reflection stays where what the test checks IS the set of members:
  `ConstantsTest.outputFormatValuesAreUnique` reads every public constant of `OUTPUT_FORMAT`, so a
  constant added later is covered too (a hand-written list would not be). No tests that only check that
  a class implements an interface or that a member exists (the compiler does that).
- **Test support:** `TestSupport` builds a small report design in code (TITLE parameter, name/amount
  fields), writes it as `.jrxml`, provides a mocked `IDataSet`, CSV/XML data, and a real
  `JasperReportsServer` wired to a mocked `IServerAccess` with a `@TempDir` reports directory.
- **Existing tests:** `ReportPathsTest` and `JasperReportsServerSecurityTest` (path containment, one
  test per CodeQL path-injection case), `JasperReportsServerReportTest` (compile/load/list/fill on the
  server), `JasperReportRunnerTest` (fill from dataset/CSV/XML/foundset, every OUTPUT_FORMAT,
  virtualizers, exporter parameters), `JasperReportsProviderTest` (scripting API for headless,
  smart and NG client), plus the small `JSArgumentsUnwrapTest`, `DatasetDataSourceTest`,
  `JasperReportsUtilTest`, `ConstantsTest`.
- **`ApplicationServerRegistry.get()` blocks** until a singleton is set (for instance in `getReportDirectory()`
  when `directory.jasper.report` is not set). Tests that reach it must set the singleton first, as
  `JasperReportsServerDefaultsTest` does. Surefire has a 60 s default JUnit timeout so a test that still
  blocks fails instead of hanging the build.
- **Path security:** every client supplied file or directory name goes through `ReportPaths.resolveInside`
  (canonical, per path segment). New server methods that touch files must use it and get a test in
  `JasperReportsServerSecurityTest`.
- **Commands:** `./mvnw -B test`; single class: `-Dtest=ClassName -Djacoco.skip=true`.
- **Coverage:** the build fails below 90% line coverage (`jacoco-check`, bound to the `test` phase; use
  `-Djacoco.skip=true` with `-Dtest=...`). CI uploads `target/site/jacoco/jacoco.xml` to the combined
  Servoy coverage job on Jenkins (master only). New code should come with tests so the coverage does not drop.
- **More test helpers:** `ServingClient` (a mockable client access with `serveResource`/`showURL`, as the NG
  client has), `JasperReportsServerDefaultsTest` sets the `ApplicationServerRegistry` singleton once per JVM
  (the directory comes from a static field) so `getReportDirectory()` without a setting can be tested.

## AGENTS.md

Always read `AGENTS.md` at the start of your work if present. It contains the tool usage
policy and the post-edit checklist you must follow.

## Gotchas

- **Client/server split:** the plugin has a client part (`JasperReportsPlugin`,
  `JasperReportsProvider`) and a server part (`JasperReportsServer`,
  `JasperReportRunner`). They talk over RMI through `IJasperReportsService`. Everything passed
  across that interface must be `Serializable`, and a signature change there breaks old
  clients/servers; keep it backwards compatible where possible.
- **Plugin registration:** the two plugin classes are listed in
  `src/main/resources/META-INF/services/com.servoy.j2db.plugins.IPlugin` (ServiceLoader file).
  A new plugin class has to be added there.
- **Servoy jars are `provided`.** The runtime classes come from the Servoy installation. The compile
  version is `servoy.version` in `pom.xml`; do not use API newer than the oldest Servoy version the
  plugin should run on.
- **Dependencies live only in `pom.xml`.** `.classpath` is m2e-generated; do not add jars to git.
  A new or upgraded Jasper module needs the `jasperreports` core exclusion (see the existing
  entries) and, if Servoy already ships a transitive jar, an exclude in `src/main/assembly/zip.xml`.
- **JasperReports upgrades:** bump `jasperreports.version`, then check the zip contents, `install.txt`
  and `upgrade.txt`. Recent commits (`update to jasperreports 7.0.8`, `skip exporting jars present
  in servoy core`) show the pattern.
- **javaflow:** subreports are executed by a continuation-based runner (SVYX-1135). The
  `jasperreports-javaflow` jar replaces the standard core jar; do not add the standard core jar back.
- **`servoy-extension.xml` is generated documentation** for the Servoy Developer. Edit it
  consistently with the Javadoc/annotations in code and keep its XML valid.
- **Large classes:** `JasperReportsProvider` (~1900 lines) and `JasperReportsServer`
  (~1100 lines) hold most of the logic. Prefer small, localized changes there.
- **Build outputs are not source:** `target/` and `bin/` are generated and git-ignored; never edit them.
