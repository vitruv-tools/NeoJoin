# Testing

Every behavior change needs tests in the affected module. CI runs `./mvnw clean verify` on Linux, macOS and Windows (see [CI](development.md#ci)), so tests are platform independent: files that a test writes go into a `@TempDir`, and a test does not assume path separators or line endings. Test resources are checked out with the line endings of the platform (CRLF on Windows), so a test that depends on line endings normalizes the text first. Do not build URIs, names or comparison strings from `Path.toString()`; use `Path.toUri()` or normalize to `/`.

## General Rules

* Tests use JUnit Jupiter and AssertJ. Test class names end in `Test` (integration tests that run against the shaded jar end in `IT`), the classes are usually package-private, and method names state the behavior that is tested (`implicitClassIsLinkedToSuperClassWithEquivalentReference`).
* Prefer the custom AssertJ assertions over raw `assertEquals` in `frontend/language` and `backend-emf`, and extend the existing `*Assertions` classes instead of inlining checks.
* One layer tests one thing. Every validator message has a parse test; the AQR tests assert structure; generation tests only cover what the AQR does not prove; backend tests cover behavior at transformation time. What a validation rule rejects is not tested again in the AQR, generation or transformation tests.
* Run a single test class with `-am` (see [Build](development.md#build)).
* Code that moves into another module needs tests in that module, because coverage is counted per module (see [Sonar](development.md#ci)).

## Test Models

Test models go into files, never into Java strings: meta-models and instance models are `.ecore` and `.xmi` resource files that tests load or copy into a `@TempDir`. They can then be opened in the Ecore editor, and malformed XML is visible. Queries in parse, AQR and transformation tests stay as text blocks (`parse("""...""")`).

**One resource folder per test.** Where a test needs the file layout (model paths, queries, instance models, content that is broken on purpose), the files are resource files named after the test method, for example `frontend/language/src/test/resources/collector/package/<test>/`, `.../collector/instance/<test>/` and `frontend/cli/src/test/resources/transform-errors/<test>/`. The test finds its folder through `TestInfo` in a `testFolder()` helper, so the layout that the test assumes is visible next to the test. Tests that change files (for example removing a read permission) or build them (archives) use a `@TempDir`. Integration tests whose test methods all share one model path use one resource folder per test class (`frontend/ide/src/test/resources/definition/`). CLI folders stay outside `queries/` and `models/`, which the parameterized tests scan.

**Shared models.** The module `test-resources` holds the meta-models and instance models that at least two modules load: `restaurant`, `reviewpage`, `imdb`, `kennel`, `eobject-ref` and `type-casts` in `src/main/resources/models/`, and `restaurants.xmi` and `reviews.xmi` in `instances/`. It has no code and no dependencies, and it is not deployed (`maven.deploy.skip`). `frontend/language`, `frontend/ide`, `backend-emf` and `frontend/cli` depend on it with test scope and load the files from the class path (`/models/restaurant.ecore`, `/instances/restaurants.xmi`). The restaurant models are the default example of the tests.

* A model that only one module uses stays in that module, also when the meta-model is shared. The language-only models are `bank`, `cyclic`, `foodref`, `menu`, `order`, `supplier-a`, `supplier-b` and `wallet` (`frontend/language/src/test/resources/models/`); `backend-emf` has `kennel.xmi`, `eobject-ref.xmi` and `type-casts.xmi`; the CLI has its own pizza, library, movies and smarthome models, and its `results/`, `params/` and `queries/`. The case studies of `conformancevalidator` also stay there. Move a model into `test-resources` when a second module needs it.
* Test code is not shared between modules, and test jars are never deployed. `backend-emf` has its own small base class instead of using the one of `frontend/language`, because a shared base class would need `frontend/language`, which would make a cycle with the tests of `frontend/language`.
* Models of `test-resources` are in its jar when the build reaches `package` (`verify`, CI). A test that needs one as a model path (a directory or file name) copies it into a `@TempDir` with `getResourceAsStream`; turning the class path URL of such a resource into a `Path` only works in `test` runs. `SourceModelDefinitionIT` does this for `restaurant.ecore`.
* The CLI integration tests need real directories as model paths. The POM of `frontend/cli` therefore copies all `models/**` and `instances/**` of the source directory of `test-resources` into `target/test-classes` (`maven-resources-plugin`, execution `copy-shared-test-models`, phase `generate-test-resources`) next to its own models, so every shared model is on the CLI model path. It copies the files instead of unpacking the jar, because the jar does not exist in builds that stop before `package` (MDEP-98). Keep the namespace URIs of the models unique, and keep shared instance files that must not be CLI inputs out of `instances/`.
* References between meta-models in test models use namespace URIs (`http://example.org/supplier/a#//Food`). `order.ecore` references `Food` in `supplier-a.ecore` and `supplier-b.ecore` this way (both packages are named `supplier`; the tests do not import them), which tests that a query reaches classes of packages it does not import. Relative references (`other.ecore#//Food`) also resolve, because the test base classes and `PackageModelCollector` load each meta-model with the absolute URI of its resource.

## Modules

### frontend/language

Tests are in `src/test/java/tools/vitruv/neojoin/`. `AbstractIntegrationTest` creates the package registry of the test's meta-models (`getMetaModelPaths()`) and a `NeoJoinStandaloneSetup`; `HasPackageRegistry` and `PackageRegistryUtils` (`lookup("restaurant", "Restaurant", "name")`) find meta-model elements; `AbstractKennelTest` is the base for the inheritance tests with `kennel.ecore`.

* `parse/*ParseTest` extend `AbstractParseTest`: `parse("""<query>""")` adds the header with the export and the imports (the restaurant meta-model as `rest` and the review page meta-model) and returns the syntax tree with the issues. `ParseAssertions` checks them: `hasNoIssues()`, `hasNoErrors()`, `hasExactlyIssues("message", ...)` for the full list of issues, `hasIssueWithSeverity(severity, "message")` and `hasIssueAt("message", "marked text", ...)` for the locations of the issues with a message (it compares the marked parts of the query text; use it only where the location is essential).

  ```java
  var result = parse("""
      from Restaurant r create {
          first: Food := null
      }
      """);

  assertThat(result).hasExactlyIssues("Food cannot be resolved.");
  ```

* Most `aqr/*AQRTest` extend `AbstractAQRTest` (the tests that use the kennel models go through `AbstractKennelTest`), which builds the AQR (`parse(...)` returns an `AQR`), and use the fluent `AQRAssertions` and `AQRTargetClassAssertions` (`hasTargetClass(name, consumer)`, `sourceIs(...)`, `hasCopiedAttribute(...)`, `hasNoMoreFeatures()`, ...). Assert exhaustively with the `hasNoMore*` methods.
* Call `parse(...)` once per test method: the inferred JVM type of the query is defined per parse, and a second call in one method defines it again.
* **Scoping** (`NeoJoinScopeProvider`) has no test class of its own; it is tested through parse tests. A reference resolves if the query has no "X cannot be resolved." issue (`hasNoIssues()`), and fails with `hasExactlyIssues("X cannot be resolved.")`. Cover forward references (a target declared later), unnamed queries (the name is inferred from the source class), subqueries (the name comes from the inferred expression type), escaped names (`^Name`) and names that must not resolve (source classes, qualified names). `InheritanceParseTest` has cases under "grammar and scoping".
* `parse/ConformsParseTest` covers the `conforms to` clause with reference meta-models such as `foodref.ecore`.
* `generation/InheritanceGenerationTest` checks how inheritance maps to the generated view type; the structure of the AQR is covered by the AQR tests.
* `collector/*Test` cover the model collectors, see [Loading Models](architecture.md#loading-models) for the behavior. Each test that needs files has its own resource folder (see "One resource folder per test" in Test Models).
* Name conflicts: `menu.ecore` (`Menu.root: Root`, `Root.dishes: Food[*]`) has class names that also exist elsewhere (`Food` in `restaurant`, `Root` as the default root class name), for the name conflicts of implicit classes. `wallet.ecore` (class `Money`) and `bank.ecore` (data type `Money`) test the name clash with data types.

### frontend/ide

* `NeoJoinFileSystemScannerTest` and `custom/EcoreElementLocatorTest` are ordinary tests (surefire). The locator tests cover CRLF line breaks and a byte order mark (created in the test), and tabs, umlauts, several roots and nested packages (resource files in `src/test/resources/ecore-element-locator/`).
* The language server tests are integration tests (`integration/*IT`, failsafe) that run in `verify` against the shaded jar. The failsafe configuration excludes the compile and runtime dependencies from the class path (`classpathDependencyScopeExclude`), so a class that the jar lacks fails the test. The normal test class path contains every dependency, also those that the jar leaves out, which hides such a problem. Language server requests that may need classes of a dependency belong in an IT, not in a surefire test.
* Helpers: `InProcessLanguageServer` starts a `NeoJoinIdeServer` like `ide.Main` without streams, with one directory as workspace folder and meta-model path. It declares the client capability `workspace.workspaceFolders`, so that Xtext uses the folders instead of the deprecated root URI. It sends the requests definition, references, first published diagnostics and view type generation, and `changeDocument` edits an open document. `QueryText` finds positions by searching the query text; use `positionAfter` for a cursor behind a name (`positionAtEndOf` is the last character, inside the name).
* `NeoJoinIdeServerIT` covers diagnostics, view type generation, go to definition and references of variables and parameters. `SourceModelDefinitionIT` has its own server (the restaurant model, the small `animals.ecore` and `dogs.ecore` and the query of `src/test/resources/definition/`, copied into a `@TempDir`) for go to definition into `.ecore` files; split a test class by feature when the tests need another setup. `VisualizationGeneratorIT` calls `VisualizationGenerator` directly with the models of `src/test/resources/visualization/`, copied into a `@TempDir` (packages that are not imported, Ecore references, sub packages). `ImplicitClassCacheIT` edits a document to catch a stale cache of the implicit classes (the cache is per resource, and only a language server edits and validates a document in the same resource).
* In `frontend/ide`, `MetaModelGenerator` and `VisualizationGenerator` are only tested in ITs (surefire tests in `frontend/language` and `backend-emf` exercise `MetaModelGenerator`). On the plain surefire class path of `frontend/ide`, `MetaModelGenerator.generate` can fail with `MissingResourceException` for `_UI_DiagnosticRoot_diagnostic`, a key of an EMF resource bundle that the shaded jar provides (its POM merges the `plugin.properties` files). The jar has no PlantUML, so a test of the visualization calls `VisualizationGenerator` directly.
* Content assist has no tests.

### backend-emf

`AbstractTransformationTest` (the only class of the module's tests that imports the frontend: `NeoJoinStandaloneSetup`, `Parser`, `AstPackage` and `MetaModelGenerator`) parses the query, generates the view type and runs the `Transformator` with the instance models. `DefaultTransformationTest` loads the restaurant, review page and type cast meta-models and instance models. A test extends it, calls `transform("""<query>""")` and asserts with `InstanceModelAssertions` and the predicate helpers of `InstancePredicates` (`named(...)`, `and(...)`, `attribute(...)`), finishing with `.hasNoMoreInstances()`:

```java
var result = transform("""
    from Restaurant r where r.name.startsWith("Pizzeria") create { r.name }
    """);

assertThat(result)
    .hasInstance("Restaurant", named("Pizzeria Toni"))
    .hasNoMoreInstances();
```

The tests need `frontend/language` (queries are parsed and view types generated), so it is a test-scope dependency; main code must not use it. `AbstractKennelTest` is the base class of the inheritance tests with the kennel model (`kennel.ecore` from `test-resources`, `kennel.xmi` of the module).

### frontend/cli

The tests in `cli/integration/` are end-to-end tests that call `new CommandLine(new Main()).execute(...)`. `GenerateTest`, `CheckTest`, `MetaModelPathTest` and `TransformTest` are parameterized over the query names in `src/test/resources/queries/` (the meta-model path is a directory, a sub directory or a jar in `models/`). They compare the output with `src/test/resources/results/` using EMF Compare (`Utils.compareEcoreFiles` and `compareInstanceFiles`), ignoring the order of elements. `ParameterTransformTest` uses the instance models of `params/`, `ConformanceTest` the conformance queries and `TransformErrorTest` the folders in `transform-errors/`.

### conformancevalidator

Unit tests for `RuleUtils`, `Strictness` and `Violation` (`rules/RuleUtilsTest`, `rules/StrictnessTest`, `ViolationTest`), plus `ConformanceValidatorIntegrationTest` over the case-study pairs in `src/test/resources/case-studies/Pair_*` (`*-viewtype.ecore` against `*-reference.ecore`). The rules themselves are tested through these case studies. A new rule needs an entry in `ALL_RULES` of `ConformanceValidator` and a row in the rule table of [Conformance Validation](conformance-validation.md).

### expression-parser

The parser tests build Xbase syntax tree nodes with the `fixtures/X*Fixtures` helpers (`src/test/java/.../manual_pattern_matching/fixtures/`).

### common

`common` has unit tests for its helpers (`EMFUtilsTest`, `ClassifierNamesTest`, `AssertionsTest`, ...). The module `model` has no tests of its own; `frontend/language` tests the AQR through the AQR tests.
