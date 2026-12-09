# Architecture

## Components

The following diagram shows the main components of NeoJoin (yellow boxes) and their inputs and outputs (grey boxes).

![Components of NeoJoin with their inputs and outputs](architecture.svg)

The **language frontend** parses the given query and, together with the referenced source meta-models, generates an abstract representation of the query (AQR). The **target meta-model generator** uses the AQR to generate an Ecore meta-model for the view (the view type). The **transformation engine** transforms source instance models into an instance of the view using the AQR and the view type. In this repository, the transformation engine is the EMF backend (`backend-emf`). Other backends take its place, see [Backends](#backends).

For a query `restaurants.nj` the EMF path is: `Parser` loads and validates the query (Xtext) and `AQRBuilder` turns the validated syntax tree into the `AQR`; `MetaModelGenerator` generates the view type (an `EPackage`) from the AQR; `Transformator` creates the instance of the view type from the source instance models.

| Module                 | Content                                                                                                                                                                                                                                                   |
| ---------------------- | --------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `bom`                  | Versions of the libraries that the NeoJoin artifacts bring along (no code), see [Development](development.md#bom).                                                                                                                                        |
| `common`               | Generic helpers without Xtext dependency: `Assertions`, `Pair`, `Result`, `Utils`, `Enumerated`, `Mutable`, `TypeCasts`, `EMFUtils`, `RelativeURIResolver`, `ClassifierNames`. Used by all modules except `conformancevalidator` and `expression-parser`. |
| `model`                | The AQR as Java records and sealed interfaces (`AQR`, `AQRFeature`, `AQRSource`, `AQRFrom`, `AQRJoin`, ...) and the interface `ExpressionInterpreter`. Backends and other consumers of the AQR depend on this module.                                     |
| `conformancevalidator` | Compares a generated view type with a reference meta-model (EMF Compare) and evaluates the differences against rules. Standalone, see [Conformance Validation](conformance-validation.md) and the module [readme](../conformancevalidator/readme.md).     |
| `expression-parser`    | Parses Xbase expressions into a chain of reference operators, for all backends that need the navigation of a reference expression as data.                                                                                                                |
| `frontend/language`    | The Xtext language, the AQR builder and the view type generator, see [Language Frontend](#language-frontend).                                                                                                                                             |
| `frontend/ide`         | The language server on top of `frontend/language`, see [Language Server](#language-server).                                                                                                                                                               |
| `frontend/cli`         | The command line tool (picocli `Main`, `ParameterResolver`): collects models, calls `Parser`, `MetaModelGenerator` and `Transformator` directly, and prints issues.                                                                                       |
| `backend-emf`          | The EMF backend, see [EMF Backend](#emf-backend).                                                                                                                                                                                                         |
| `test-resources`       | Test meta-models and instance models that tests of several modules share (resources only), see [Testing](testing.md).                                                                                                                                     |

Details of the rows:

* **`expression-parser`**: The reference operators (`ReferenceOperator`) are in the sub module `model`, the parser with `ManualPatternMatchingStrategy` in `parser`. The TGG backend uses the module, see [Other Backends](#other-backends). It stays in this repository because nothing in it is specific to triple graph grammars.

`frontend/language` depends on `common`, `model` and `conformancevalidator`; `frontend/ide` on `frontend/language`; `frontend/cli` on `frontend/language` and `backend-emf`; `backend-emf` on `common` and `model` (and on `frontend/language` for its tests only).

## Language Frontend

The module `frontend/language` contains the [Xtext grammar for NeoJoin](../frontend/language/src/main/xtext/tools/vitruv/neojoin/NeoJoin.xtext) ([Xtext grammar reference](https://eclipse.dev/Xtext/documentation/301_grammarlanguage.html)) and the code that turns a query into an AQR and a view type. Xtext generates the parser, the syntax tree classes (package `tools.vitruv.neojoin.ast`, for example `ViewTypeDefinition`, `MainQuery`, `From`) and base classes such as `AbstractNeoJoinValidator` into `frontend/language/target/generated-sources/xtext-*` and `frontend/ide/src-gen/` (both git-ignored). Generated files are not edited: change `NeoJoin.xtext` or `workflow/generate.mwe2` and rebuild without the profile `skip-code-generation`.

### Packages

The root package `tools.vitruv.neojoin` contains `Parser` (parses a file or an Xtext resource, validates it and builds the AQR; it returns a sealed `Result` with the issues, and the AQR on success), the Xtext setup classes `NeoJoinStandaloneSetup` (initializes the language with the package registry of the source meta-models and provides `Parser` and `ExpressionHelper`) and `NeoJoinRuntimeModule` (Guice bindings), and small helpers (`Constants`, `Formatting`, `SourceLocation`, `QueryModelExpressionTypeConfiguration`).

* `aqr` - AQR generation. Xtext provides an abstract representation of the input query file. The `AQRBuilder` performs various normalizations to generate the AQR from Xtext's query representation. These normalizations include:
    * inferring feature types based on the given expressions
    * transforming subqueries into top-level queries
    * generating queries for classes which are referenced but not explicitly generated from a query (implicit classes)
    * populating query target classes with features when no body was provided (for example `from Food create`)
    * collecting declared query parameters and their types for resolution during transformation
    * wiring the super classes of target classes (declared via `extends`) and linking implicit classes to the target classes of their source super classes (if they have equivalent features)
    * applying inheritance: a feature that overrides an inherited feature takes its type and modifiers, and all inherited features must be overridden
    * not generating root references for abstract classes

  `AQRBuilder` assumes a validated syntax tree and throws `AQRInvariantViolatedException` otherwise.
* `collector` - collecting input models (meta or instance) from a given search path, see [Loading Models](#loading-models)
* `generation` - target meta-model generation from the AQR (`MetaModelGenerator`)
* `jvmmodel` - Xtend expressions (= Xbase) work on Java classes.
    * To allow for expressions to reference classes and attributes of Ecore models, the `SourceModelInferrer` generates Java representations of the input Ecore models.
    * In order to use the type checking that is provided by Xtext, we need to tell Xtext what local variables are in scope of each expression. This is done in the `QueryModelInferrer`, which creates a method for each expression and defines local variables as parameters.
    * `ExpressionHelper` infers expression types for the AQR and evaluates expressions (see [Expression Interpreter](#expression-interpreter)).
    * `extensions/` contains the built-in functions that queries can call (static methods in `*Extensions` classes, for example the aggregations `avg` and `sum`).
* `scoping` - provides scoping information, for example meta-models available for import, classes that can be referenced in queries, and the explicit types of features (data types, target classes of queries and implicit classes)
* `utils` - helpers that determine information from the query without building the AQR, for example the type of a feature (`FeatureTypeResolver`), the features of a class (`FeatureInfoResolver`, `InheritedFeatures`) and the implicit classes (`ImplicitClassCollector`, `ImplicitSuperClassFinder`). The implicit classes depend on the types of all features, and the feature type scope and several validation rules need them, so `ImplicitClassCache` caches them per resource, see [Implicit Class Cache](#implicit-class-cache).
* `validation` - custom validation rules for queries that cannot be expressed as part of the grammar, for example duplicated names. `NeoJoinValidator` contains the rules for the whole query (duplicated parameter aliases and target class names, a single root, a join needs a body, and the `conforms to` check, see [Conformance](#conformance)); it composes the validators of one topic each with `@ComposedChecks`: `ImportValidator`, `SourceValidator` (`from` and `join` clauses), `FeatureValidator`, `FeatureModifierValidator`, `InheritanceValidator`, `ImplicitSuperClassValidator` and `TargetClassNameValidator`. `MessageFormatting` writes classifiers in messages, see [Classifier Names in Messages](#classifier-names-in-messages).

The Java packages of this module (and of `frontend/ide`) lie directly below `tools.vitruv.neojoin`, see [Package Names and Xtext Stubs](development.md#package-names-and-xtext-stubs).

### Conformance

If the query has a `conforms to` clause, `NeoJoinValidator.checkConformance` (an `EXPENSIVE` check) first looks up the reference `EPackage` in the registry of the source meta-models and reports an error if it is missing. It then builds the AQR, generates the view type and reports each `Violation` of the `ConformanceValidator` as an error on the clause. The check is skipped if the resource has syntax or linking errors or if `AQRBuilder` rejects the query with an `AQRInvariantViolatedException`. `conforms` and `strict` are reserved words: keywords are reserved everywhere in a query, including expressions (escape them with `^`).

### Inheritance

The rules of the language for `abstract`, `extends` and `from extends` are described in the readme section [Abstract Classes and Inheritance](../readme.md#abstract-classes-and-inheritance). This section maps them to the code.

* `from extends X` and `join extends X` set `AQRFrom.includeSubClasses`. `AQRTargetClass` has `isAbstract()`, `superClasses()` and `allSuperClasses()`; the feature kinds `AQRFeature.Kind.Override` and `Kind.Abstract` mark overridden and abstract features (`Override` shadows `java.lang.Override`, hence `@java.lang.Override` in `AQRFeature`).
* `AQRBuilder` applies the inheritance: an override takes the type and modifiers of the overridden feature, and it links implicit classes (the targets of copied references) to the target class of their nearest source super class, but only if they have an equivalent feature for each inherited one (`EMFUtils.findInNearestSuperClasses`, shared with the validator); otherwise the validator warns.
* `InheritanceValidator` and `ImplicitSuperClassValidator` check the rules: acyclic inheritance, overrides of all inherited features with matching modifiers, types and multiplicity, features inherited from one declaration, and ambiguous or unmatched implicit super class links.
* Sub classes are never created implicitly: a reference to an instance that no query selects fails at transformation.
* `MetaModelGenerator` sets `abstract` and `eSuperTypes` and skips `Override` features. The EMF backend creates no instances of abstract classes (they have no root reference), and `TargetMap` resolves references to instances of sub classes.
* `abstract` is a reserved word of the grammar.

### Implicit Classes

The rules of the language for implicit classes and the root class are described in the readme section [Implicit Classes and the Root Class](../readme.md#implicit-classes-and-the-root-class). This section maps them to the code.

`AQRBuilder` creates the target class of an implicit class for a copied or inferred reference to a source class that no query selects. For an abstract source class, an explicit abstract class without source that has its name is used instead (`FeatureTypeResolver.findExplicitAbstractQuery`, `AQRBuilder.getOrCreateTargetClass`); for a concrete source class this is a name conflict.

`TargetClassNameValidator` keeps the names of the view type unique:

* An implicit class must not have the name of a query's target class, of another implicit class (the same class name in another meta-model) or of the implicit root class.
* The names of the containment references in the root class must not collide with each other (`TargetClassNameValidator.checkRootReferenceNames`) or with the features of an explicit root class (`FeatureValidator.checkRootFeatureCollision`); both include implicit classes.
* Target classes (queries and implicit classes) must not have the name of a data type of the imported packages or of Ecore (`checkQueryNamesAgainstDataTypes`, `checkImplicitClassNamesAgainstDataTypes`; data types from `AstUtils.getFeatureTypeDataTypes`): the view type would have two classifiers with one name, and a feature type would be ambiguous.

### Explicit Types of Features with Implicit Classes

The feature type scope (`NeoJoinScopeProvider.createFeatureTypeScope`) offers data types (parent scope), queries by target class name and implicit classes by name. A feature can therefore have the type of an implicit class: `first: Food := r.sells.head`. The reference then points to the source `EClass` (`FeatureTypeResolver` turns it into `ImplicitReferenceType`). A value is assignable if its source class is the named class or has an implicit class linked to it as implicit sub class (`ImplicitSuperClassFinder.isSameOrImplicitSubClass`, used by `FeatureValidator.checkImplicitClassType` and for overrides in `InheritanceValidator`).

Only implicit classes that exist through another reference can be named: the explicitly typed feature itself is not a cause, so the type cannot be resolved if no other reference creates the implicit class. `ImplicitClassCollector` checks `eIsSet(FEATURE__TYPE)` instead of calling `getType()`, because resolving the type there makes linking cyclic.

### Implicit Class Cache

`ImplicitClassCache` (`utils`) caches the `ImplicitSuperClassFinder` (with the implicit classes) per resource in Xtext's `IResourceScopeCache`. Determining them infers the types of all features, and the scope of every feature type link and several validation rules need them, so without the cache the work repeats per feature and rule and the validation time grows quadratically with the number of explicitly typed features. The cache is cleared on every content change of the resource. Resolving proxies is only a touch notification and does not clear it; installing or discarding the derived JVM model does. Only a language server edits and validates a document in the same resource, so only there a stale cache could show; `ImplicitClassCacheIT` in `frontend/ide` edits a document and fails with a cache that never evicts.

### Classifier Names in Messages

Validation messages and the transformation errors of `TargetMap` write classifiers (source classes, enumerations, data types) as a query writes them. `ClassifierNames` (`common`) is used by `validation/MessageFormatting` with the imports of the query, by `TargetMap` with the imports of the AQR (only when it throws), and by the visualization for the type names of attributes.

* A classifier is written with its simple name, unless another candidate of the same kind has it. Then the qualified name is used (import alias or, for a package that is not imported, its name, then sub packages), and if that is still ambiguous, the namespace URI in parentheses after the name.
* The candidates are the classes of the imported packages, or the data types of the imported packages and Ecore, each with the packages these reference (`EMFUtils.getReferencedRootPackages`).
* Single names are quoted, lists are not (`formatNames` for feature names). Type mismatch messages stay unquoted like Xbase's.


### References to Ecore Classes

Source meta-models may reference classes of the Ecore meta-model (for example `EObject`) without it being on the meta-model path. Ecore is recognized as EMF's `EcorePackage.eINSTANCE`, and the generated view type keeps the Ecore class as the type (no copy). At transformation, such a reference points to the view instance created from the referenced source instance; another query must select that instance. Otherwise the transformation fails: no query selects the instance, or more than one does. A copy of `Ecore.ecore` on the meta-model path is replaced by EMF's Ecore with a warning; a meta-model that references a local copy by relative path is left out.

### Expression Interpreter

`ExpressionHelper.Interpreter` reads the fields of any `EObject` via `eGet`, so expressions work on dynamic and on generated EMF classes.

## Backends

A backend takes the AQR (and the view type) and produces something from it: the EMF backend transforms instance models, the TGG backend generates triple graph grammars. The language does not know its backends: there is no backend interface and no registry, and the CLI has no switch to select one. The CLI calls the `Transformator` of the EMF backend directly; any other backend is used through its own Java API.

### Contract Between Language and Backend

What a backend consumes from this repository:

* **The AQR**: the types of the module `model` (the records `AQR`, `AQRExport`, `AQRSource`, `AQRFrom`, `AQRJoin`, `AQRImport` and `AQRParameter`, the class `AQRTargetClass` and the sealed interface `AQRFeature` with its records), produced by `Parser.parse` (`Parser.Result.Success.aqr()`). `Parser` validates the query first: user errors are validation issues, never an invalid AQR (the language server builds the AQR without validation and treats an `AQRInvariantViolatedException` as an invalid query). The conditions, feature expressions and grouping expressions in it are Xbase `XExpression`s. The root references are the features of kind `AQRFeature.Kind.Generate` of `aqr.root()`; a backend does not recompute their names.
* **Expression evaluation**: the interface `ExpressionInterpreter` (module `model`) evaluates an `XExpression` in an evaluation context: `createContext()` and `evaluate(expression, context)`, which returns the value or the thrown exception as a `Result`. The variables of an expression are the aliases of the sources of its target class, the query parameters and, for a class with a single source without joins and without an alias, `it` (`IFeatureNames.IT`). A backend that also binds `it` for an aliased source does no harm, but the language does not offer it there. `ExpressionHelper` (module `frontend/language`) implements the interface, and `NeoJoinRuntimeModule` binds it. A backend gets the instance from `NeoJoinStandaloneSetup.getExpressionHelper()` (or from the Guice injector). The expressions can only be evaluated with the resources and type information that the frontend builds, which is why the frontend provides the implementation.
* **The view type**: `MetaModelGenerator` (module `frontend/language`, package `generation`) generates the `EPackage` of the view from the AQR and returns it with an EMF `Diagnostic` and a trace from AQR classes to source and target classes (`ModelInfo`). The generator does not throw for a problem in the generated package.
* **Source instance models**: `InstanceModelCollector` (package `collector`) loads the `.xmi` files of a model path into a `Map<EPackage, Resource>`, one resource per root package of the source meta-models, and reports problems as issues (see [Loading Models](#loading-models)).
* **Parameters**: a `Map<String, Object>` from parameter name to value for the parameters declared in the query (`AQR.parameters()`). The CLI resolves the values of the command line (`ParameterResolver`, package-private in `frontend/cli`).

A backend must not need `frontend/language` in its main code beyond this list. `backend-emf` follows this rule: its POM has `frontend/language` with test scope only (the tests parse queries and generate view types), and its main code uses `model`, `common`, Xtext's Xbase types and `ExpressionInterpreter`. The reason is that a backend needs the AQR and a way to evaluate its expressions, not the Xtext language, so other consumers of the AQR can take the same position; no enforcer rule bans the dependency, because the tests need it. New generic helpers go into `common`, helpers that need Xtext stay in `frontend/language`.

### EMF Backend

The module `backend-emf` (artifact `tools.vitruv.neojoin.transformation.emf`, package `tools.vitruv.neojoin.transformation.emf`) is unidirectional and state-based: it transforms the current state of source instance models into a new instance of the view type. The entry point is `Transformator`:

```java
var transformator = new Transformator(
    expressionInterpreter,   // evaluates feature expressions and conditions
    aqr,
    viewType,                // the EPackage from MetaModelGenerator
    sourceInstanceModels,    // Map<EPackage, Resource> from InstanceModelCollector
    parameters               // Map<String, Object>
);
EObject root = transformator.transform();
```

`transform()` can be called once. It creates the instance of the root class of the view type and returns it.

**Source pipeline.** For the target class of a query with a source, `InstanceSourceFactory` builds a pipeline of `InstanceSource`s in `transformation/emf/source/`, each providing a stream of `InstanceTuple`s (one instance per `from` or `join` of the query):

1. `FromSource` provides the instances of the `from` class in the instance model of its root package (including sub classes for `from extends`).
2. `InnerJoinSource` or `LeftJoinSource` (both based on `AbstractJoinSource`) join the next class to the tuples, using the join condition.
3. `FilterSource` applies each `where` condition.
4. `GroupingSource` groups the tuples by the grouping expressions (a `group by` clause). `Transformator` adds it after the steps above, because `InstanceSourceFactory` does not build it. It does not implement `InstanceSource`, because a group is a list of instances per class and cannot be an `InstanceTuple`.

`ExpressionEvaluator` creates the evaluation contexts for these steps with the source aliases and the parameters as variables and calls the `ExpressionInterpreter`. A target class without source yields a single instance.

**Two phases.** `transform()` first creates all target instances: the root instance, then the instances of every target class that has a root reference (`Kind.Generate`), registering each with its source instances in the `TargetMap`. The features are populated in a second phase (delayed actions), because a reference can point to an instance that is not created yet. Features are evaluated with the context of their source tuple. Attribute values are cast to the type of the feature (`TypeCasts`) and enumeration literals are mapped to the literals of the target enumeration.

**`TargetMap`** maps source instances to the target instances created from them and their target classes. A reference feature looks up the target instance for the referenced source instance and the target class of the reference type (including its sub classes); a reference to an Ecore class looks it up regardless of the target class. The lookup throws a `TransformatorException` if there is no target instance (for example because no query selects the referenced source instance) or more than one.

**Errors.** `TransformatorException` is thrown for errors that the user can cause: a failing expression, a target instance that is already contained in another instance (multi-containment), and the lookup errors of `TargetMap`. It optionally carries the element of the query that caused it (`getSourceElement()`, an `EObject` of the syntax tree), which the CLI maps to a location in the query file. Internal errors use `Assertions.check`; a source instance model that is missing for a `from` class fails with an `IllegalArgumentException`, which the collector problems normally explain (see [Loading Models](#loading-models)).

### Other Backends

The experimental TGG backend in [NeoJoin-TGG-Backend](https://github.com/vitruv-tools/NeoJoin-TGG-Backend) is bidirectional and incremental, based on triple graph grammars with eMoflon::Neo and Neo4j. It consumes the AQR through its own Java API and uses `expression-parser` from this repository. It is not available in the CLI.

## Language Server

The language server (`frontend/ide`, main class `tools.vitruv.neojoin.ide.Main`) is the Xtext language server with NeoJoin-specific services (bindings in `NeoJoinIdeModule`, `custom/`), a visualization service (`visualization/`, requests `visualization/full`, `visualization/referenced`, `visualization/selected`) and a view type generation service (`generation/`, request `viewtype`). It collects the meta-models once at startup (collector issues are shown as messages) and does not watch the meta-model files afterwards. The server only reads and writes the LSP on stdin and stdout, so `Main` redirects `System.out` to the log file or discards it.

The command line of the language server (a shaded jar of the module `frontend/ide`):

| Option                               | Description                                                                                                                                                                 |
| ------------------------------------ | --------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `-m`, `--meta-model-path=MODEL-PATH` | Model path to find referenced meta-models, as for the CLI. Required.                                                                                                        |
| `--excluded-directories=NAMES`       | Names of directories that are not indexed (for example build output), separated by semicolons, see [Indexing and Excluded Directories](#indexing-and-excluded-directories). |
| `--log[=LOG-FILE]`                   | Writes output to a log file (`neojoin-ide-debug.log` if no file is given).                                                                                                  |
| `--trace`                            | Logs the LSP messages as well. Requires `--log`.                                                                                                                            |
| `--stdio`                            | Accepted for language clients that append it; has no effect.                                                                                                                |

The shaded jar does not contain PlantUML. Without it, the language server works, but visualization requests fail with an error that says PlantUML is missing. Editor integrations that support the visualization have to ask their users for a PlantUML jar and start the language server with it on the class path, see [Visualization](#visualization).

### Go to Definition

Xtext loads the resource of the target and asks its language for the location. Java types (`java:/Objects/...`) and the types inferred from the source meta-models (resource `SourceTypeRegistry`, see `jvmmodel/SourceModel`) have none, so `ResolvableDefinitionsDocumentSymbolService` skips targets without a registered `IResourceServiceProvider` and returns an empty result instead of an exception.

Elements of source meta-models (classes, imports, declared types, features of `using`) have the location of their start tag in the `.ecore` file. `EcoreElementLocator` finds it by walking the containment path of the element through the XML with StAX. `SourceModelElements` maps what a query names, and the inferred JVM elements (`r.name`), to the Ecore element; a `JvmField` is mapped by its position among the members, which is the position of its feature in `getEAllStructuralFeatures()`, never by name. An inherited feature opens the file of the super class. A feature in a join condition has two definitions, the feature of each joined class.

Limits: there is no location for models in jars, for registered packages such as Ecore itself, for files with several root elements and for unreadable files. The location uses the line and column of StAX, because its character offset in the JDK is unreliable. A file whose element at that position has another name than the loaded element has no location; the meta-models are loaded when the server starts, so a changed file can point to the wrong element until the server restarts. Rename does not work for elements of `.ecore` files.

### References of Variables and Parameters

`QueryModelInferrer` infers each feature, condition and join expression as a method of its own, with one `JvmFormalParameter` per variable (`from Restaurant r`) and query parameter (`param`), all associated with the same declaration. Xbase's `JvmModelTargetURICollector` adds all of them only when the search starts at the declaration, so `SourceElementTargetURICollector` maps an inferred element to its primary source element first. The declarations name their element `alias`, not `name`, which Xtext's `getElementWithNameAt` does not recognize: `AliasAwareEObjectAtOffsetHelper` adds `From.alias`, `Import.alias` and `Parameter.alias`. It also looks one character earlier when the cursor is directly behind a name (not when it is at the start of the next identifier, as in front of `length` in `r.name.length`). Document highlight uses only the `SourceElementTargetURICollector`: Xtext's highlight service resolves the element with `resolveElementAt`, not `getElementWithNameAt`.

### Visualization

`VisualizationGenerator` builds a PlantUML class diagram of the source meta-models, the view type and the arrows between source and target classes. There are three modes: `Full` (all classes of the view type and of the source meta-models), `Referenced` (all classes of the view type and the source classes that its queries copy or reference) and `Selected` (only the selected classes of the view type and their source classes). Imported meta-models are drawn as packages named by their import alias and the view type as a package of its own, with an id that cannot clash with an alias. A diagram can also refer to classes of root packages that the query does not import (for example the source class of an implicit class). Such a package, Ecore included, is drawn with the stereotype `<<external>>` and contains only the classes and enumerations that arrows point to; its id cannot clash with an alias either. Super classes from Ecore are not expanded, and attribute types are written as text. If a query declares parameters, the corresponding diagram includes a legend of all parameters along with their respective types. All PlantUML syntax is in `PlantUMLBuilder`; `VisualizationGenerator` decides what is drawn. The server renders the diagram to SVG with PlantUML, which runs Graphviz (`dot`); the request stops waiting after a timeout, but the rendering continues. PlantUML has `provided` scope in the IDE jar to keep the jar small, so an editor integration puts a PlantUML jar on the class path (`java -cp <ide>.jar<sep><plantuml>.jar tools.vitruv.neojoin.ide.Main`); a request fails with an error when it is missing. The PlantUML version that the language server is built against is managed in the root `pom.xml`. The request `viewtype` generates the view type of a query and saves it next to the query as `<query>.nj.ecore`; it fails while the query has errors.

### Headless Mode and Child Processes

`ide.Main` sets `java.awt.headless=true` first. PlantUML initializes AWT also for SVG (text measurement); without headless mode, AWT initializes the GUI toolkit of the platform after the first visualization (on macOS, a Java icon appears in the Dock). There is no automated test, because the effect is only visible on macOS. The server never opens a window.

Rendering starts Graphviz processes through PlantUML. They can outlive their request (PlantUML does not stop them when the rendering times out) and would keep running after the server exits. A shutdown hook destroys the descendant processes with `destroyForcibly`: `dot` keeps no state, and a gentler `destroy` first would delay the exit. The hook runs when the server exits normally (after the exit notification or when the client closes the connection), not when the process is killed. There is no automated test, because the integration tests start the server in-process; the manual scenarios are in [Server Lifecycle Tests](https://github.com/vitruv-tools/NeoJoin-for-VS-Code/blob/main/docs/server-lifecycle-tests.md) of the NeoJoin-for-VS-Code repository.

### Indexing and Excluded Directories

A Maven build that copies `.nj` files into `target/classes` makes the server index both the source and its copy, and every query of the copy is reported as "already defined". `NeoJoinFileSystemScanner` skips directories by name when the server indexes a workspace folder. The server has no built-in list of names: they come from `--excluded-directories` (names separated by semicolons, default empty, see `ide/Main.java`), which the editor integration sets, for example to `target;bin;build;node_modules;.git`.

## Loading Models

All models are loaded into resource sets created by `EMFUtils.createResourceSet(registry)` (the resource set of the meta-models is created without a registry argument; the meta-models fill its registry themselves). Such a resource set
* reads and writes `.ecore` and `.xmi` files (the resource factories are registered on the resource set, not globally),
* finds meta-models by namespace URI among the packages of the given registry, then in the global package registry `EPackage.Registry.INSTANCE` (Ecore itself and the generated EMF packages on the class path; a package registers itself when it is first used), so that models are loaded with the meta-models that the queries use,
* never loads anything from the network: EMF would otherwise download the namespace URI of an unknown meta-model (`http://example.org/x`) as its location.

The collectors find the files of a model path (`ModelPath.findFiles`) and load them (`AbstractModelCollector.loadResources`) in the order of the path and, within a directory or archive, sorted by path; a file that several entries contain (a directory and a file in it) is loaded once. Empty entries (`;a`, `a;;b`, an empty path) are ignored; otherwise they would stand for the working directory. Problems do not stop the loading; each one is a `CollectorIssue` with a severity. The CLI prints the issues as `[WARNING] ...` and `[ERROR] ...` and does not transform if the instance models have an error; the language server shows the issues of the meta-models as messages when it starts.

| Problem                                                                                                                                       | Meta-models (`PackageModelCollector`)                                                                                                                                                                                              | Instance models (`InstanceModelCollector`)                                                                                                                                                                                          |
| --------------------------------------------------------------------------------------------------------------------------------------------- | ---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | ----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| Path entry is invalid, does not exist or is a file with another extension                                                                     | Warning, entry skipped                                                                                                                                                                                                             | Warning, entry skipped                                                                                                                                                                                                              |
| Directory cannot be read, archive cannot be opened                                                                                            | Warning, the unreadable directory or file is skipped and the rest of the entry is loaded; an archive that cannot be opened is skipped                                                                                              | Warning, the unreadable directory or file is skipped and the rest of the entry is loaded; an archive that cannot be opened is skipped                                                                                               |
| File cannot be loaded, or contains no package or no model elements                                                                            | Warning, file skipped (a query importing the meta-model reports it as unknown)                                                                                                                                                     | Warning, file skipped (a transformation that selects instances of its meta-model reports the instance model as missing, unless the root element names the meta-model: the file then counts as its instance model, see the last row) |
| Package with the namespace URI of a global package (for example a copy of Ecore)                                                              | Warning, the global package is used instead (queries can import it, and the instance models are loaded with it); a meta-model that references the copy by file instead of by namespace URI is left out with a warning that says so | –                                                                                                                                                                                                                                   |
| Several packages with one namespace URI                                                                                                       | Warning, none of them is used, and meta-models that reference them are left out too                                                                                                                                                | –                                                                                                                                                                                                                                   |
| Meta-model references a class, enumeration or data type outside the path or a data type without instance class, or has a feature without type | Warning, meta-model left out, also every meta-model that references it (a sub package is left out on its own, its parent package stays)                                                                                            | –                                                                                                                                                                                                                                   |
| Instance model of a meta-model that is not in the registry (the namespace of the root element, also if the file cannot be loaded)             | –                                                                                                                                                                                                                                  | Warning, file skipped (a query cannot import that meta-model)                                                                                                                                                                       |
| Instance model with roots of several meta-models                                                                                              | –                                                                                                                                                                                                                                  | Used as instance model of each of them                                                                                                                                                                                              |
| Root element of a class in a sub package                                                                                                      | –                                                                                                                                                                                                                                  | Used as instance model of the root package, by which the transformation looks it up                                                                                                                                                 |
| Several instance models of one meta-model                                                                                                     | –                                                                                                                                                                                                                                  | Error, also if some of the files cannot be loaded (counted by the root package of their root elements)                                                                                                                              |

## Package Registries

EMF finds meta-models (`EPackage`s) by their namespace URI in package registries: a map from namespace URIs to packages, optionally with a delegate registry that is asked for URIs it does not contain. NeoJoin uses these registries:

| Registry                                                                                                                                   | Contents                                                                                                                      | Used for                                                                                                                                                                                    |
| ------------------------------------------------------------------------------------------------------------------------------------------ | ----------------------------------------------------------------------------------------------------------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| Registry returned by `PackageModelCollector.collect()`                                                                                     | The meta-models on the meta-model path (including sub packages; the global package instead of a copy of it), without delegate | Everything that asks for the source meta-models of a query: imports, expression types and `conforms to`.                                                                                    |
| Package registry of the resource set in `PackageModelCollector`                                                                            | All loaded meta-models with a namespace URI that is not registered globally; delegates to the global registry                 | Loading the meta-models: references between them and to Ecore types.                                                                                                                        |
| Package registry of the resource sets for instance models (`InstanceModelCollector`) and parameter models (`ParameterResolver` in the CLI) | A copy of the registry returned by `collect()`, delegates to the global registry                                              | Finding the meta-model of an `.xmi` file by namespace URI, also references to Ecore elements (`<type xsi:type="ecore:EDataType" href="http://www.eclipse.org/emf/2002/Ecore#//EString"/>`). |
| Global registry `EPackage.Registry.INSTANCE`                                                                                               | Ecore and the packages registered in the JVM                                                                                  | Only through the delegation of the other registries; NeoJoin does not add packages to it.                                                                                                   |
| Package registries of the resource sets for queries (`Parser`, the language server)                                                        | Default (delegate to the global registry)                                                                                     | Nothing NeoJoin relies on: imports in a query resolve through the scope provider.                                                                                                           |

Details of the rows:

* **Registry returned by `PackageModelCollector.collect()`**: The meta-models available for import (`NeoJoinScopeProvider`), the Java types that expressions use (`SourceModelInferrer`, which infers all packages of the registry plus Ecore) and the reference meta-model of `conforms to` (`NeoJoinValidator`) come from it. The CLI passes it to `NeoJoinStandaloneSetup`, the language server through `NeoJoinIdeSetup.Registry`.
* **Package registry of the resource set in `PackageModelCollector`**: It also holds meta-models that are left out afterwards (for a namespace URI that several files define, the first one), so that references between meta-models resolve. References to other meta-models by namespace URI (`http://example.org/supplier#//Food`) resolve to the meta-models on the path, references to Ecore types (`http://www.eclipse.org/emf/2002/Ecore#//EString`) through the global registry.

The registry returned by `collect()` has no delegate on purpose: `EMFUtils.collectAvailablePackages` follows delegates, so with one, every package of the JVM would be offered for import and inferred.

Every feature of a collected meta-model needs a type, every class, enumeration and data type that it uses as super class or feature type must be in the returned registry or in Ecore, and every data type needs an instance class, because `SourceModelInferrer` maps each of them to a Java type. Meta-models that break this rule are left out (see the table in [Loading Models](#loading-models)), for example a meta-model that uses a data type of XMLType, which is only in the global registry. A copy of a global package is replaced only if the global package was used before: generated packages register themselves when they are first used. Ecore and XMLType are registered as soon as a `.ecore` file is loaded (neither is in the global registry before the first load). The packages of Xtext and Xbase (for example `JavaVMTypes`) are registered when `NeoJoinStandaloneSetup` is created, which the CLI and the language server do after collecting the meta-models. A copy of such a package on the path is used like any other meta-model, for the queries and for loading the instance models.
