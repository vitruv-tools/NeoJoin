# Development

This page is for contributors: how to build the project, code conventions, error handling, CI, dependencies, and how issues and pull requests are handled. [Architecture](architecture.md) describes the components and [Testing](testing.md) the tests.

## Build

The project is a Maven multi-module build with the Maven wrapper `./mvnw` and the parent POM `tools.vitruv:parent`. Building needs JDK 21 or later (CI uses Temurin 21). All commands run from the repository root:

```sh
./mvnw clean compile                      # regenerate the Xtext code (MWE2) and compile; needed after a fresh clone or a grammar change
./mvnw test -P skip-code-generation       # compile and test without regenerating the Xtext code (much faster)
./mvnw verify                             # full build including the jars and the integration tests (CI runs ./mvnw clean verify)
./mvnw clean verify -P coverage           # with JaCoCo coverage (used by the Sonar job)

# one test class in one module (-am builds the modules it depends on from the working tree)
./mvnw test -P skip-code-generation -pl frontend/language -am \
  -Dtest=JoinParseTest -Dsurefire.failIfNoSpecifiedTests=false
```

The Xtext generator needs a patched ANTLR 3.2 generator. It downloads it from `download.itemis.com` (HTTPS, then HTTP) on first use and stores it as `.antlr-generator-3.2.0-patch.jar` in the working directory of the build, which is the repository root when you run `./mvnw` there (the file is git-ignored). A fresh checkout therefore needs network access to that server for its first build, even with a complete local Maven repository. CI caches the file per operating system, keyed by the root `pom.xml` (which sets the Xtext version), so only the first build after a change of that file downloads it; an outage of the server fails a job only then.

Profiles:

* `skip-code-generation` (in `frontend/language`) disables the `exec-maven-plugin` that runs the Xtext generator. It fails with "package tools.vitruv.neojoin.ast does not exist" when the generated sources in `target` are stale, for example after pulling a grammar change. Run `./mvnw clean verify` once to regenerate them.
* `checkstyle` (root POM) runs the optional style check, see [Checkstyle](#checkstyle).
* `coverage` (parent POM) adds the JaCoCo agent and report.

Use `-am` with `-pl <module>`: without it, Maven resolves the other modules of the project from the local or the snapshot repository instead of building them from the working tree. A step that needs the jar of another module (for example the unpacking of the dependency licenses) only works when the build reaches `package`; `compile` and `test` stop before.

Build artifacts:

* CLI: `frontend/cli/target/tools.vitruv.neojoin.frontend.cli-<version>.jar` (shaded, main class `tools.vitruv.neojoin.frontend.cli.Main`, needs Java 21).
* Language server: `frontend/ide/target/tools.vitruv.neojoin.frontend.ide.jar` (shaded, main class `tools.vitruv.neojoin.ide.Main`, needs Java 21). It does not contain PlantUML (`provided` scope, see [Visualization](architecture.md#visualization)).
* Neither shaded jar has a sources jar. The contents of the jars' `META-INF` are described in [Jar Metadata and Licenses](jar-metadata-and-licenses.md).

Xtext generates code into `frontend/language/target/generated-sources/xtext-*` and `frontend/ide/src-gen/` (both git-ignored). Opening the repository in an IDE before the first `./mvnw compile` shows errors for the missing classes.

## Java Level

All modules compile with `--release 21` (`maven.compiler.release` in the root `pom.xml`); no module overrides it. The CLI and the language server jar need Java 21. Preview features of Java 21 (string templates, unnamed patterns and variables, unnamed classes) are not used: they need `--enable-preview`.

To raise the Java level, change `maven.compiler.release` in the root `pom.xml`, the `java-version` of the CI jobs, the requirement lines in the readmes and developer docs of all four repositories and the Java texts of the VS Code extension (setting description, hint when Java cannot be started, readme). Check which Java level Xtext and the Dependabot ignore rules assume.

### Package Names and Xtext Stubs

The Java packages of a module start with its artifact ID below `tools.vitruv.neojoin`: `common` has `tools.vitruv.neojoin.common`, `model` has `tools.vitruv.neojoin.model`, `frontend/cli` has `tools.vitruv.neojoin.frontend.cli`, `backend-emf` (artifact `tools.vitruv.neojoin.transformation.emf`) has `tools.vitruv.neojoin.transformation.emf`, and the sub modules of `expression-parser` have `tools.vitruv.neojoin.expression_parser.parser` and `tools.vitruv.neojoin.expression_parser.model` (a hyphen becomes an underscore). Two modules never share a package.

The exception are `frontend/language` and `frontend/ide`, the two modules of the Xtext project. Their packages lie directly below `tools.vitruv.neojoin` (`aqr`, `collector`, `generation`, `jvmmodel`, `scoping`, `utils`, `validation` and the root package with `Parser` and the stubs in the language module; `ide` with `custom`, `generation` and `visualization` in the IDE module), so that the generated Xtext code, the stubs that Xtext expects and the hand-written classes are on one level. The Xtext language is named `tools.vitruv.neojoin.NeoJoin` (users of the language need not know the module structure), and Xtext derives the IDE package `tools.vitruv.neojoin.ide` from it.

Do not move the Xtext stubs: `NeoJoinRuntimeModule` and `NeoJoinStandaloneSetup` (root package), `NeoJoinJvmModelInferrer` (`jvmmodel`), `NeoJoinScopeProvider` (`scoping`), `NeoJoinValidator` (`validation`), and `NeoJoinIdeModule` and `NeoJoinIdeSetup` (`ide`). Xtext would generate new ones in the default locations.

## Conventions

* **Formatting** (`.editorconfig`): 4 spaces indentation (2 for YAML and `pom.xml`), UTF-8, a final newline, no trailing whitespace. Multi-line argument lists and record components go one per line with the closing parenthesis on its own line.
* **Null-safety:** every package of the modules `common`, `model`, `conformancevalidator`, `frontend/*` and `backend-emf` has a `package-info.java` with `@NullMarked`, except `tools.vitruv.neojoin.ide.generation`. The packages of `expression-parser` have none. Add one for each new package. Mark nullable things with `org.jspecify.annotations.@Nullable`. `@NullUnmarked` is only used where frameworks inject fields (picocli in the `Main` classes).
* **Modern Java:** records for data (all AQR types except `AQRTargetClass`, which needs identity), `sealed interface` with records for sum types (`Parser.Result`, `common.Result`, `AQRFeature`), pattern matching for `instanceof` and for `switch` (over a sealed type without `default`, so that the compiler rejects a missing case), `var` for locals, text blocks, `"...".formatted(...)`, streams, switch expressions and sequenced collections (`getFirst()` instead of `get(0)`).
* **Preconditions:** use the static helpers in `tools.vitruv.neojoin.common.Assertions`. `require(...)` throws `IllegalArgumentException` for bad arguments, `check(...)` and `fail(...)` throw `AssertionError` for internal invariants. They are annotated with `@Contract`, so null analysis understands them. `AQRBuilder` uses `invariant(...)` and `invariantFailed(...)` of `AQRInvariantViolatedException` for the same purpose.
* **Javadoc** on public classes and non-trivial methods, with `@param`, `@return`, `@see` and `@implNote`. Inline comments are short lowercase phrases (`// load file + parse`).
* **Xtext idioms:** dependency injection with Guice `@Inject`, bindings in `NeoJoinRuntimeModule` and `NeoJoinIdeModule`. Custom validation goes into a `ComposableValidator` subclass that is registered in `@ComposedChecks` of `NeoJoinValidator`, with `@Check` methods that call `error(message, object, AstPackage.Literals.X__Y)`. Shared syntax tree helpers live in `utils/AstUtils`. A validation rule that reports the issue of a query without name marks the whole query, because Xtext falls back to the node of the object when the feature has no text, so new rules need no condition for that case (`NeoJoinValidator.duplicatedTargetClassName` still has one).
* **Built-in query functions** are static methods in `jvmmodel/extensions/*Extensions.java` (for example `sum` and `avg` in the aggregation classes). Add a new class to `Extensions.All`.
* **Generated code** is never edited, see [Build](#build).
* The `Abstract*` test base classes are named by repository convention, also when the prefix names a base class of feature tests.

### Checkstyle

`checkstyle.xml` (line length 120, no wildcard imports, indentation 4; Javadoc is not required, only the format of existing Javadoc is checked) is optional and part of the Maven profile `checkstyle`. The code is not reformatted to it. The local commands are in the readme section [Code Style](../readme.md#code-style); the CI job is described in [CI](#ci).

## Error Handling

* **User errors in queries** are reported as Xtext validation issues, never as exceptions. `Parser.parse` returns `Result.Failure(issues)` if any issue has severity `ERROR` (or `Failure` without issues if the resource is empty) and `Result.Success(aqr, issues)` otherwise (warnings are still reported).
* **AQR construction** assumes a validated syntax tree. Violations throw `AQRInvariantViolatedException`. If a user error can reach the `AQRBuilder`, the fix is a validator rule, not a catch.
* **Transformation errors caused by the user** (expression evaluation failures, multi-containment, dangling or duplicate references) throw `TransformatorException`, which carries an optional element of the query (`getSourceElement()`, an `EObject` of the syntax tree). The CLI maps it to a location in the query file with `SourceLocation.from`.
* **Meta-model generation** returns an EMF `Diagnostic` alongside the package instead of throwing.
* **Model collectors** report problems as `CollectorIssue`s with a severity and never throw for user input; see [Loading Models](architecture.md#loading-models) for the problems and their severities.
* **The CLI** (`Main.call()`) is the catch boundary. It maps `ParameterResolutionException`, `IllegalArgumentException` (for example a query file with another extension), `TransformatorException`, `IOException` and EMF `WrappedException` (for example a proxy that fails during the transformation) to `[ERROR] ...` lines on stderr and exit code 1. Issues of the query are printed as `[SEVERITY] message (location)`, collector issues as `[SEVERITY] message`; an error among the instance model issues stops before the transformation (exit code 1). Diagnostics of the generated view type and a failed validation of the generated instance model are printed (`[WARNING] Generated instance model failed validation:`) and do not change the exit code.
* **Conformance violations** are validation errors on the `conforms to` clause (`Violation.toString()`), also shown in the CLI as issues. A missing reference meta-model is reported as "Reference metamodel not found: <uri>".
* Programmer errors and unreachable branches use `Assertions.check` and `fail` (`AssertionError`) or `IllegalStateException`. Input and output helpers mostly wrap checked exceptions in a plain `RuntimeException`.

## CI

The workflow `.github/workflows/ci.yml` runs on pull requests to `main`, nightly (`0 2 * * *`, on `main`) and on manual dispatch. Its jobs:

| Job                           | Runs on                                                       | Content                                                                                                                                          |
| ----------------------------- | ------------------------------------------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------ |
| `build-maven`                 | Ubuntu                                                        | `./mvnw clean verify --fail-at-end` (Java 21); uploads the CLI and the language server jar as the artifact `cli-and-ide` (names without version) |
| `checkstyle`                  | Ubuntu, after `build-maven`                                   | style check of all modules, see the paragraph "Checkstyle job"                                                                                   |
| `build-maven-other-platforms` | macOS and Windows, after `build-maven`                        | the same `./mvnw clean verify`                                                                                                                   |
| `sonar`                       | Ubuntu, after `build-maven`                                   | `./mvnw clean verify sonar:sonar -P coverage` for nightly runs and for pull requests of this repository that Dependabot did not open             |
| `deploy-snapshot`             | Ubuntu, after `build-maven` and `build-maven-other-platforms` | nightly snapshot deployment on `main`, see [Nightly Snapshots](#nightly-snapshots)                                                               |

Code and tests have to work on Linux, macOS and Windows. `sonar` does not depend on `build-maven-other-platforms`, so the analysis still runs when macOS runners are unavailable. `deploy-snapshot` depends on it (`ci.yml`, `needs: [build-maven, build-maven-other-platforms]`): a failing macOS or Windows build skips the nightly deployment. This is intended: a snapshot is only published if it builds and passes the tests on all three platforms.

**Checkstyle job.** It runs `./mvnw checkstyle:check@validate -P checkstyle` with `-Dcheckstyle.severity=error -Dcheckstyle.failsOnError=false -Dcheckstyle.failOnViolation=false` on all modules, and the next step fails the job if a `checkstyle-result.xml` contains `severity="error"`. The parent POM hardcodes `failsOnError=true`, so the profile passes it on as a property. Reason for the two steps: a failing Maven module would skip the modules that depend on it, and the job should list the violations of all modules. Warnings are listed in the same file as `<error severity="warning">`.

**Sonar.** SonarCloud counts coverage per module. Code that moves into another module is new code there and counts as uncovered unless that module has its own tests; tests of other modules do not help. Results of a pull request are readable without login through the public API of SonarCloud (`api/issues/search` and `api/measures/component_tree` with `componentKeys=vitruv-tools_NeoJoin` and `pullRequest=<n>`).

## Nightly Snapshots

The job `deploy-snapshot` runs `./mvnw clean deploy -P snapshot -DskipTests` on `main` for the nightly run and on manual dispatch (only in the repository of `vitruv-tools`). The repository (`https://central.sonatype.com/repository/maven-snapshots/`) and the GPG signing of the profile `snapshot` come from the parent POM; the secrets are `CENTRAL_USERNAME`, `CENTRAL_PASSWORD`, `OSSRH_GPG_SECRET_KEY` and `OSSRH_GPG_SECRET_KEY_PASSWORD`. The parent POM declares the repository with snapshots enabled, so projects with this parent need no extra configuration.

* There is no release of NeoJoin yet. The other repositories build against the nightly snapshot until the first release (to Maven Central).
* **Not deployed:** `frontend/cli` and `test-resources` (`maven.deploy.skip`). The BOM is deployed as a POM, see [BOM](#bom). A module that attaches a test-jar would have it deployed, so no module attaches one.
* **Credentials:** Maven sends the credentials of a server in `settings.xml` only to the origins it can link to the server's ID. For the ID `central` of the parent POM it only knows `https://repo.maven.apache.org`, so the job declares `https://central.sonatype.com` as an origin of that server (`mvn-server-repository-origins` of `setup-java`). Without it, Maven warns "Not using credentials of server 'central'" and the deployment fails with HTTP 401.
* The language server module is deployed as the shaded jar without a sources jar (`createSourcesJar` is false). It has a timestamped file name in the snapshot repository (`tools.vitruv.neojoin.frontend.ide-0.1.0-20261124.120140-19.jar`). Look it up in `https://central.sonatype.com/repository/maven-snapshots/tools/vitruv/tools.vitruv.neojoin.frontend.ide/0.1.0-SNAPSHOT/maven-metadata.xml` (`snapshotVersion` with extension `jar`). The VS Code extension reads the metadata and saves the jar as `tools.vitruv.neojoin.frontend.ide.jar`.
* Central removes stale snapshots after 90 days.
* GitHub can start a scheduled run hours after its cron time, and the other repositories run at a similar time, so they may build against the snapshot of the previous night.
* When the signing fails with `gpg: no default secret key`, check the expiry date of the GPG key first.

## Dependencies

Dependabot proposes Maven and GitHub Actions updates daily; it does not propose an ignored update again, so whoever changes the trigger of an ignore rule revisits the rule. Dependency versions are in two places: `bom/pom.xml` and the root `pom.xml`, which imports the BOM (see [BOM](#bom) below). Modules declare the libraries whose classes they use, without versions. The enforcer rule `requireUpperBoundDeps` fails the build when Maven picks a lower version (the nearest in the tree) than another dependency asks for: manage the version in the BOM if the NeoJoin artifacts bring the library to other projects, otherwise in the root `pom.xml`, with a comment on who asks for it.

| Dependency                                       | Rule                                                  | Reason                                                                                                                 | Update trigger                                             |
| ------------------------------------------------ | ----------------------------------------------------- | ---------------------------------------------------------------------------------------------------------------------- | ---------------------------------------------------------- |
| `org.eclipse.xtext:*`                            | managed in the BOM; the parent POM pins the generator | The generator and the libraries have to be in step, see below.                                                         | A parent POM that pins a newer generator.                  |
| `org.antlr:antlr-runtime`                        | ignored in `dependabot.yml`, managed in the BOM       | Xtext requires `[3.2.0,3.2.1)`; its parsers use `Token.EOF_TOKEN`, removed in ANTLR 3.5 (`NoSuchFieldError` in tests). | An Xtext release that requires a newer runtime.            |
| `org.eclipse.osgi`, `org.eclipse.equinox.common` | managed in the BOM                                    | The versions that the related repositories need, higher than those of Xtext and EMF Ecore, see below.                  | `requireUpperBoundDeps` reports a version that is too low. |

* **Xtext:** the generator is a dependency of the `exec-maven-plugin` that the parent POM configures; the libraries, including the IDE libraries of the language server, are managed in the BOM. Raise both together: a library update alone leaves the generator behind, and the new libraries may ask for newer versions of other dependencies. The generator rejects JUnit 5, so `workflow/generate.mwe2` sets `junitVersion = "6"`. NeoJoin-TGG-Backend and NeoJoin-for-Vitruvius get the Xtext version through the BOM; NeoJoin-for-Vitruvius manages the Xtext generator itself and keeps it at the same version.
* **Order of declarations:** the `<dependencies>` of a module are in groups, separated by an empty line: modules of this repository, other libraries, then the same two groups with `test` scope. A declaration whose presence or scope is not obvious has a comment. In the `<dependencyManagement>` of the root `pom.xml`, the import of the BOM is the first entry: of several imported BOMs that manage the same library, the first one wins (an entry of the POM itself wins regardless of its position).
* **Declaring dependencies:** a module declares the libraries whose classes its code uses, also when another dependency brings them. When only the tests use a library but the main code needs it at run time through another dependency, the declaration keeps the compile scope and has a comment: a direct declaration with `test` scope demotes the transitive compile dependency in that module, so the library drops out of the shaded jars. `./mvnw dependency:analyze` does not see supertypes (`backend-emf` needs `emf.common` and `xtext.util` for supertypes of the types it uses) and is unreliable for the shaded modules `frontend/ide` and `frontend/cli`. Check a candidate by compiling and by running the tests against the packaged jar.
* **OSGi framework:** the language server jar contains `org.eclipse.osgi` (find references needs it), the CLI jar does not. The exclusion is in three places of `frontend/cli/pom.xml` (shade `artifactSet`, `excludedArtifacts`, `excludeArtifactIds`); change them together.
* **Eclipse platform versions:** Xtext and EMF Ecore ask for lower versions of `org.eclipse.osgi` and `org.eclipse.equinox.common` than the BOM manages. The BOM has the versions that `org.eclipse.core.resources` asks for, which NeoJoin-TGG-Backend and NeoJoin-for-Vitruvius use. With lower ones their builds fail `requireUpperBoundDeps`, and a lower `equinox.common` next to their `core.resources` fails with a `SecurityException` (signer information of `org.eclipse.core.runtime`).

Third party licenses of the jars: see [Jar Metadata and Licenses](jar-metadata-and-licenses.md).

### BOM

The module `bom` (artifact `tools.vitruv.neojoin.bom`, `pom` packaging) manages the versions of the libraries that the NeoJoin artifacts bring to the projects that build on them, and of the test libraries they share (AssertJ, JUnit). The root `pom.xml` and the [related repositories](#related-repositories) import it (`<scope>import</scope>`) and declare these libraries without a version, so a version changes in one place and is tested in this repository before the others get it. The BOM is deployed with the nightly snapshots.

* **What goes into the BOM:** a library that NeoJoin uses and that a project building on NeoJoin resolves through a NeoJoin artifact or uses itself, including the libraries of the language server that belong to Xtext (the Xtext IDE libraries, `lsp4j`), so that all Xtext versions are in one place. A managed version has no effect on a project that does not use the library. The other libraries of the CLI and the language server (picocli, PlantUML, Gson) and the Vitruvius artifacts stay in the root `pom.xml`: the Vitruvius versions of NeoJoin-for-Vitruvius follow its own Vitruvius version. Plugin versions cannot be shared through a BOM.
* **Parent:** the BOM has the Vitruvius parent POM as its parent, not the root `pom.xml` of this repository: an import takes over all managed versions of the imported POM, including the inherited ones. So it does not get the Checkstyle settings of the root `pom.xml` either, and skips Checkstyle (`checkstyle.skip`); it has no code.
* **Update path:** Dependabot proposes the updates of the BOM libraries only in this repository. After the merge, the next nightly snapshot deploys the BOM, and the related repositories build with the new versions from their next build on (their CI passes `--update-snapshots`), without a pull request of their own. A related repository that needs a newer version of a BOM library (for example a higher `org.eclipse.osgi` or `equinox.common` for newer Eclipse platform jars) raises it here first.
* **Reactor:** the root `pom.xml` imports the BOM from the reactor with `${project.version}`; a fresh checkout and builds of single modules (`-pl`) work without installing the BOM first.

## Related Repositories

Other repositories of <https://github.com/vitruv-tools> build on this one. They use the artifacts of the current `0.1.0-SNAPSHOT` from the Maven Central snapshot repository (deployed nightly from `main`), so a fresh clone builds without a local NeoJoin build. They import the [BOM](#bom) for the versions of the libraries they share with this repository. What they use is an external interface of this repository:

| Repository                                                                     | Uses                                                                             |
| ------------------------------------------------------------------------------ | -------------------------------------------------------------------------------- |
| [NeoJoin-for-VS-Code](https://github.com/vitruv-tools/NeoJoin-for-VS-Code)     | The shaded language server jar, started with command line options.               |
| [NeoJoin-TGG-Backend](https://github.com/vitruv-tools/NeoJoin-TGG-Backend)     | `model` and `expression-parser`; in tests also `frontend/language` and `common`. |
| [NeoJoin-for-Vitruvius](https://github.com/vitruv-tools/NeoJoin-for-Vitruvius) | `model`, `common` and `frontend/language`.                                       |

Details of the rows:

- **NeoJoin-for-VS-Code**: The shaded language server jar is started with `--meta-model-path`, `--excluded-directories`, `--trace` and `--log` (Java from its setting `neojoin.javaPath`, else `JAVA_HOME`, else the `PATH`). It passes `-Djava.awt.headless=true` and relies on the shutdown hook in `ide.Main` that ends the Graphviz processes. It reads the nightly snapshot through `maven-metadata.xml`.
- **NeoJoin-TGG-Backend**: In its tests it uses from `frontend/language` and `common` the classes `NeoJoinStandaloneSetup`, `Parser`, `PackageModelCollector`, `MetaModelGenerator` and `EMFUtils`. It is not connected through the CLI.
- **NeoJoin-for-Vitruvius**: From `common` it uses `Pair` and `EMFUtils`; from `frontend/language` the setup classes, `Parser`, `ExpressionHelper`, `SourceModelInferrer`, `TypeRegistry`, `PackageModelCollector`, `MetaModelGenerator`, `ModelInfo`, `QueryModelExpressionTypeConfiguration`, `SourceTypeRegistryInitialization`, `TypeResolutionException` and the syntax tree class `ViewTypeDefinition`. Its `NeoJoinVitruvBuildSetup` extends `NeoJoinStandaloneSetup` and overrides the injection module.

To check a change against them before it is in the nightly snapshot, install this repository into a scratch local Maven repository and build the other repository against it:

```sh
./mvnw install -DskipTests -Dmaven.repo.local=/path/to/scratch-repository
cd ../NeoJoin-TGG-Backend   # or NeoJoin-for-Vitruvius
./mvnw clean verify -Dmaven.repo.local=/path/to/scratch-repository
```

The scratch repository keeps your real local repository free of the changed snapshots. Start it as a copy of `~/.m2/repository` (about 830 MB) to build offline. List which classes of this repository they import before changing or moving them.

## Issues and Pull Requests

* **Issue types and labels.** Issues have the type Bug, Feature or Task (pull requests have none). Labels: the `area:` labels that fit (`language`, `ide`, `cli`, `emf backend`, `build`, `docs`, `tests`), `refactoring`, `breaking change` (the release notes in `.github/release.yml` list these pull requests under "Breaking changes"), `dependencies` (Dependabot sets it; the release notes list these pull requests under "Dependency updates"), `status: blocked` or `status: needs discussion` for open items, and `good first issue`. Labels do not repeat what the issue type or the close reason says (bug, feature, duplicate, not planned). `area: vs code extension` is archived (pull requests from before the extension moved to its own repository).
* **Milestones** are only for issues ("Release v0.1", "Release v1"). A pull request that closes an issue gets none: milestones count issues and pull requests, so both would count the same change twice, and the issue moves the milestone forward when the pull request is merged. A pull request without an issue gets one only if it belongs to a release plan (for example a larger refactoring); Dependabot updates and small fixes do not. The generated release notes do not use milestones.
* **Commits and pull requests.** Short imperative subject. Pull requests are squash-merged with `(#NNN)` appended to the subject and `Fixes #N` or `closes #N` in the description when relevant. The pull request template has a section "Design decisions" for decisions on the design or architecture; record lasting decisions in the matching section of [Architecture](architecture.md), or in this document for build and process topics. Dependabot commits use the prefixes `Maven(deps):`, `Maven(deps-dev):` and `GitHub Actions(deps):`.
