# Project Context - Servoy JasperReports Plugin (servoy_jasperreports)

This project is the **Servoy JasperReports plugin**: a Servoy plugin that lets Servoy solutions
compile, fill, export and preview JasperReports reports. It is a plain Eclipse Java project
(JDT nature, no OSGi, no Maven/Tycho) built with **Ant** (`build.xml`) into a Servoy plugin
package (`install/`). It is NOT an OSGi bundle.

## Technology stack

| Aspect | Value |
|--------|-------|
| Java version | 1.8 (source and target, `JavaSE-1.8` container, compliance 1.8) |
| Build system | Ant (`build.xml`, default target `plugin_new`) |
| Project type | Eclipse Java project (`.project` javanature, `.classpath`), output folder `bin` |
| Source encoding | ISO-8859-1 (set in the `javac` task); keep new source files ASCII only |
| JasperReports | 7.0.8 (`jasperreports-javaflow`, `-pdf`, `-json`, `-excel-poi`) |
| Continuation support | `net.tascalate.javaflow.api` 2.7.5 (javaflow continuation-based subreport runner) |
| Servoy dependencies | `servoy_lib/servoy_shared_*.jar`, `servoy_smart_client_*.jar`, Rhino (`org.eclipse.dltk.javascript.rhino`) |
| Test framework | None (only the unused `JUNIT_CONTAINER/3.8.1` in `.classpath`); there are no tests |
| License | LGPL (Servoy BV header on every source file) |

## What the plugin is made of

One Java source tree: `src/com/servoy/plugins/jasperreports/` (+ `bean/` subpackage).

| Class | Role |
|-------|------|
| `JasperReportsPlugin` | `IClientPlugin` (client side). Connects to the server service `servoy.IJasperReportService` via `application.getServerService(...)` |
| `JasperReportsServer` | `IJasperReportsService` + `IServerPlugin` (server side). Registers the RMI service `servoy.IJasperReportService`, holds settings (report directory, extra directories), runs/exports reports on the server |
| `IJasperReportsService` | Remote (RMI) interface of the server service, extends `IJasperReportRunner` |
| `IJasperReportRunner` / `JasperReportRunner` | Compiles, fills and exports reports (javaflow continuation-based subreport runner) |
| `JasperReportsProvider` | Scripting object exposed to Servoy as `plugins.jasperReports` (`IScriptable`, `IReturnedTypesProvider`). Largest class (~1900 lines): `runReport`, `jasperReport`, `viewer*`, directories, etc. |
| `bean/JasperReportsServoyViewer` (+ `BeanInfo`) | Swing/Servoy bean (`beans.jasperReportsServoyViewer`) embedding the JR viewer |
| `JasperReportsWebViewer`, `CustomizedJasperViewer`, `JasperReportsPrinter` | Viewer / printing support |
| `AbstractServoyDataSource`, `JRFoundSetDataSource`, `DatasetDataSource`, `JasperReportsDataSource` | JR data sources fed from Servoy foundsets / datasets / servers |
| `JasperReportsResourceLoader`, `JasperReportsI18NHandler`, `JasperReportsUtil`, `JSArgumentsUnwrap` | Resource lookup, i18n bridge, helpers, unwrapping of JS (Rhino) arguments |
| `OUTPUT_FORMAT`, `INPUT_TYPE`, `EXPORTER_PARAMETERS`, `JR_SVY_VIEWER_DISPLAY_MODE` | `IConstantsObject` constant holders exposed to Servoy scripting |
| `servoy-extension.xml` (in the same package) | Generated scripting documentation (`servoydoc`) for beans/plugins/constants; shown in the Servoy Developer |

## Project layout

```
servoy_jasperreports/
  src/                   Java sources (+ servoy-extension.xml, images)
  lib/                   Jasper/javaflow/commons-io jars used at compile time
  servoy_lib/            Servoy jars (shared, smart_client, rhino) used at compile time ONLY
  resources/             Files packaged into the plugin: com.servoy.j2db.plugins.IPlugin
                         (META-INF/services entry: client + server plugin classes),
                         servoy_jasperreports.properties, configure.xml, jnlp, MANIFEST.MF
  packages/              Sample reports (barcode, basic, chartnscript, lib)
  build.xml              Ant build (targets: clean, init, compile, jar, plugin, plugin_new, jrbean.jar)
  servoy.properties      Template with the path to a Servoy installation (do not commit a real path)
  install.txt/upgrade.txt  Docs copied into the plugin package
  build/, install/, bin/ Build outputs (generated)
```

## Build

| Command | Action |
|---------|--------|
| `ant` (default `plugin_new`) | clean, compile, create `install/lib/servoy_jasperreports.jar` and copy the Jasper dependency jars into `install/lib/servoy_jasperreports/` |
| `ant compile` | Compile only (javac 1.8, ISO-8859-1) into `build/` |
| `ant jar` | Compile and jar (excludes `bean/**`) |

`plugin_new` reads the unpacked JasperReports 7.x project from the `jasper_project` property
(`build.xml` default is a path on a Linux machine, override with `-Djasper_project=...`).
It must have been built beforehand (`mvn clean install` + `mvn dependency:copy-dependencies
-DoutputDirectory=./alllibs`, and `index.lst` removed from groovy.jar; see the comment in `build.xml`).
`plugin_new` also deletes jars that Servoy core or other Servoy plugins already ship
(commons-*, jackson-*, log4j-api, slf4j, openpdf, poi, ...). When adding or upgrading a
dependency, check that list.

For day-to-day development and compile checks use the Eclipse project (JDT builder) via the
Eclipse MCP tools; `ant` is only needed to produce the installable plugin.

## Code conventions

- Follow the existing style of the neighbouring files: **tabs**, Allman-ish braces mixed with
  K&R in older files. Match the file you are editing, do not reformat whole files.
- Keep the LGPL / Servoy BV header on every source file.
- Java 8 only: no `var`, no records, no text blocks, no `List.of`, no `String.isBlank`.
- Log through Servoy's `com.servoy.j2db.util.Debug` (`Debug.trace/log/error`), not `System.out`.
  (Some old code uses `System.err`; do not add more.)
- Source files are ISO-8859-1: do not introduce non-ASCII characters (use `\u` escapes).
- The scripting API is public surface for Servoy solutions. Do not change signatures of
  public methods of `JasperReportsProvider`, the constants classes or the bean without a
  deprecation path; update the matching entry in `servoy-extension.xml` when you add or change
  scripted API.
- Constants classes (`OUTPUT_FORMAT`, `INPUT_TYPE`, ...) extend `IConstantsObject`; values are
  part of the persisted solution API.
- Use try-with-resources for streams and JR resources.

## Testing

There is no test project and no test framework wired in. Verification today is:
1. The Eclipse project compiles without errors (`getCompilationErrors`).
2. `ant compile` succeeds.
3. Manual run: install the plugin into a Servoy developer / application server and run a sample
   report from `packages/` (`plugins.jasperReports.runReport(...)`).

If a spec asks for automated tests, a JUnit test source folder has to be added to the
Eclipse project first (JUnit 5 is the repo-wide default in other Servoy repos; the current
`JUNIT_CONTAINER/3.8.1` in `.classpath` is a leftover). Pure-logic classes
(constants, `JSArgumentsUnwrap`, `JasperReportsUtil`) are the easiest to test; classes that need
`IClientPluginAccess`/`IServerPluginAccess` need Mockito mocks.

## AGENTS.md

Always read `AGENTS.md` at the start of your work if present. It contains the tool usage
policy and the post-edit checklist you must follow.

## Gotchas

- **Client/server split:** the plugin has a client part (`JasperReportsPlugin`,
  `JasperReportsProvider`, the bean) and a server part (`JasperReportsServer`,
  `JasperReportRunner`). They talk over RMI through `IJasperReportsService`. Everything passed
  across that interface must be `Serializable`, and a signature change there breaks old
  clients/servers; keep it backwards compatible where possible.
- **Plugin registration:** the two plugin classes are listed in
  `resources/com.servoy.j2db.plugins.IPlugin` (ServiceLoader file). A new plugin class has to be
  added there; the `jar` target copies that file into `META-INF/services`.
- **`servoy_lib/` jars are compile-time only.** The runtime classes come from the Servoy
  installation. The jar versions in `.classpath` (e.g. `servoy_shared_2024.9.0.4001_rc2.jar`)
  are not necessarily the target Servoy version; do not use API newer than they contain.
- **`.classpath` and `build.xml` are separate worlds.** `build.xml` compiles against everything
  in `lib/` and `servoy_lib/`, while `.classpath` lists specific jars. Keep both in sync when
  adding/upgrading a library (also the `delete` list in `plugin_new`).
- **JasperReports upgrades** touch `lib/*.jar`, `.classpath`, `install.txt`/`upgrade.txt`,
  `servoy_jasperreports.properties`, and the exclusion list in `plugin_new`. Recent commits
  (`update to jasperreports 7.0.8`, `skip exporting jars present in servoy core`) show the pattern.
- **javaflow:** subreports are executed by a continuation-based runner (SVYX-1135). The
  `jasperreports-javaflow` jar replaces the standard `jasperreports` core jar; do not add the
  standard core jar back.
- **`servoy-extension.xml` is generated documentation** for the Servoy Developer. Edit it
  consistently with the Javadoc/annotations in code and keep its XML valid.
- **Bean classes** (`bean/**`) are excluded from the main jar and packaged separately
  (`jrbean.jar`, with `resources/MANIFEST.MF` marking `Java-Bean: True`).
- **Large classes:** `JasperReportsProvider` (~1900 lines) and `JasperReportsServer`
  (~1100 lines) hold most of the logic. Prefer small, localized changes there.
- **Build outputs are not source:** `build/`, `install/` and `bin/` are generated; never edit them.
  Only `/bin/` is git-ignored, so do not `git add` `build/` or `install/` output by accident.
