# NeoJoin

[![GitHub Action CI](https://github.com/vitruv-tools/NeoJoin/actions/workflows/ci.yml/badge.svg)](https://github.com/vitruv-tools/NeoJoin/actions/workflows/ci.yml)
[![Quality Gate Status](https://sonarcloud.io/api/project_badges/measure?project=vitruv-tools_NeoJoin&metric=alert_status)](https://sonarcloud.io/summary/new_code?id=vitruv-tools_NeoJoin)
[![Issues](https://img.shields.io/github/issues/vitruv-tools/NeoJoin.svg)](https://github.com/vitruv-tools/NeoJoin/issues)
[![License](https://img.shields.io/github/license/vitruv-tools/NeoJoin.svg)](https://raw.githubusercontent.com/vitruv-tools/NeoJoin/main/LICENSE)

*NeoJoin* is a declarative query language for view-based model-driven software development. It creates views based on one or more source models using a declarative SQL-like syntax. This repository contains the language, the generation of the view type, a language server, a command line interface (CLI) and a unidirectional, state-based EMF backend for the model-view transformation. Other backends build on the abstract query representation (AQR) of the language, for example the backend based on triple graph grammars (TGGs) in [NeoJoin-TGG-Backend](https://github.com/vitruv-tools/NeoJoin-TGG-Backend) that supports bidirectional and incremental transformations between models and views (see [Backends](docs/architecture.md#backends)). Further tools that build on the language, such as an editor extension, live in separate repositories (see [Related Repositories](#related-repositories)).

## Features

* *Generation of the view type* (view meta-model) based on a query
* *Conformance check* of the generated view type against a reference meta-model, reported directly in the editor
* *Transformation* of models to derive an instance of a view based on a query
* Queries can *select*, *join*, *filter* and *group* classes from the source models
* *Abstract classes* and *inheritance* between classes of the view (`abstract`, `extends`), and selecting instances of sub classes (`from extends`)
* Features in the view can be *copied* from the source models, *renamed* or *calculated* based on a custom expression
* Features can have an *explicit type*: a data type, the class of a query or an implicit class
* Query conditions and feature definitions using [Xbase expressions](https://eclipse.dev/Xtext/xtend/documentation/203_xtend_expressions.html), the expression language that Xtend is based on
* Parameterizable queries with typed parameters passed at transformation time
* Language server (LSP) for code completion, diagnostics, go to definition, find references, and live visualization of the resulting view type

## Language

### Syntax Example

```
export reviewedrestaurants to "http://vitruv.tools/models/reviewedrestaurant"

import "http://vitruv.tools/models/restaurant"
import "http://vitruv.tools/models/reviewpage"

from Restaurant rest
join ReviewPage rev
    using name
where rev.reviews.length > 3
create ReviewedRestaurant {
    rest.name
    offeredDishes = rest.sells create Dish {
        it.name
        it.price
    }
    avgRating := rev.reviews.avg[ it.rating ]
    numReviews := rev.reviews.length
}
```

### Language Overview

A query file consists of a header, optional parameters and any number of queries. The examples use the restaurant example above (`Restaurant`, `Food`, `ReviewPage`). Expressions (conditions, grouping, feature values) are [Xbase](https://eclipse.dev/Xtext/xtend/documentation/203_xtend_expressions.html) expressions.

**File header**, in this order:

| Construct            | Example                                                                         | Meaning                                                                                                                                                                                                                        |
| -------------------- | ------------------------------------------------------------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------ |
| Export               | `export reviewedrestaurants to "http://vitruv.tools/models/reviewedrestaurant"` | Name and namespace URI of the view type. Required.                                                                                                                                                                             |
| Reference meta-model | `conforms to "http://vitruv.tools/models/reviewed"`                             | Checks the view type against a reference meta-model, see [Conformance Validation](#conformance-validation). Optional.                                                                                                          |
| Strict conformance   | `strict conforms to "http://vitruv.tools/models/reviewed"`                      | Like `conforms to`, but the view type has to reproduce the reference exactly.                                                                                                                                                  |
| Import               | `import "http://vitruv.tools/models/restaurant"`                                | Makes the classes of the meta-model with this namespace URI available. The meta-model has to be on the meta-model path.                                                                                                        |
| Import with alias    | `import "http://vitruv.tools/models/restaurant" as rest`                        | The alias names the import and qualifies class names, for example `rest.Store`. This is needed if imported meta-models have a class with the same name (`Store` exists in both the restaurant and the review page meta-model). |

Source meta-models may reference classes of the Ecore meta-model (for example `EObject`) without having Ecore on the meta-model path or importing it. They may also reference classes, enumerations and data types of other meta-models by namespace URI (`http://example.org/supplier#//Food`) or by relative path; the referenced meta-models must be on the meta-model path (Ecore excepted), otherwise the referencing meta-model is ignored with a message.

**Parameters** declare typed values that are passed when the query is transformed (CLI option `-p`) and can be used in expressions:

| Construct                        | Example                         | Meaning                                                                                                  |
| -------------------------------- | ------------------------------- | -------------------------------------------------------------------------------------------------------- |
| Parameter with a data type       | `param minEmployees : EInt`     | A value of a data type. The CLI supports `EString`, `EInt`, `EDouble`, `EBoolean`, `ELong` and `EFloat`. |
| Parameter with a class           | `param favorite : Food`         | An instance of a class of an imported meta-model.                                                        |
| Parameter with a list of a class | `param favorites : EList<Food>` | A list of instances of a class.                                                                          |

**Queries** consist of a source (`from`) with optional joins, filters and grouping, and a `create` clause:

| Construct               | Example                                    | Meaning                                                                                                                                                                                                                   |
| ----------------------- | ------------------------------------------ | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| Source                  | `from Restaurant rest`                     | Selects the direct instances of the source class. The alias (`rest`) is optional.                                                                                                                                         |
| Source with sub classes | `from extends Food f`                      | Selects the instances of the source class and of its sub classes.                                                                                                                                                         |
| Join                    | `join ReviewPage rev using name`           | Combines the instances of the sources. `join` is the same as `inner join`: it keeps only the combinations for which all conditions hold. `extends` works as in `from`.                                                    |
| Left join               | `left join ReviewPage rev using name`      | Keeps every instance of the sources before it, also if no instance of the joined class matches (`rev` is then `null`).                                                                                                    |
| Join on features        | `join ReviewPage rev with rest using name` | `using` compares the values of the listed features (separated by commas) of both classes for equality. `with` names the earlier source to compare with. It can be left out if the query has only one join.                |
| Join on expression      | `join Food f on rest.sells.contains(f)`    | `on` joins by a boolean expression. A join can have several conditions.                                                                                                                                                   |
| Filter                  | `where rev.reviews.length > 3`             | Keeps only the instances for which the expression is true. A query can have several `where` clauses.                                                                                                                      |
| Grouping                | `group by rest.numEmployees`               | Groups the instances by the values of the expressions (separated by commas). In the body, the aliases then stand for the instances of a group.                                                                            |
| Create                  | `create Dish { ... }`                      | Defines a class of the view type that the query creates (here `Dish`). Without a name, the class gets the name of the source class. A query with a join or grouping needs a body.                                         |
| Root class              | `create root Dashboard { ... }`            | Declares the class as the root class of the view type, see [Implicit Classes and the Root Class](#implicit-classes-and-the-root-class).                                                                                   |
| Inheritance             | `create Dish extends Item { ... }`         | Classes can extend one or more other classes of the view type (separated by commas), see [Abstract Classes and Inheritance](#abstract-classes-and-inheritance).                                                           |
| Without body            | `from extends Food create Dish`            | Copies all features of the source class, including inherited ones.                                                                                                                                                        |
| Empty body              | `from Restaurant create {}`                | Creates a class without features, unlike a missing body, which copies all features of the source class.                                                                                                                   |
| Without source          | `create Summary { ... }`                   | Defines a class that has no source; it needs a name and a body.                                                                                                                                                           |
| Abstract class          | `abstract Item { name: EString }`          | An abstract class declares features that extending classes have to define, see [Abstract Classes and Inheritance](#abstract-classes-and-inheritance). It can extend other classes: `abstract Item extends Named { ... }`. |

`using` lists only features that both classes have with the same type, and `with` names only an earlier source that has an alias.

**Features** in the body of a `create` or `abstract` clause:

| Construct     | Example                                              | Meaning                                                                                                                                                                                                                                                   |
| ------------- | ---------------------------------------------------- | --------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| Copy          | `rest.name`                                          | Copies a feature of the source class under its own name.                                                                                                                                                                                                  |
| Rename        | `title = rest.name`                                  | Copies a feature under a new name.                                                                                                                                                                                                                        |
| Calculate     | `numReviews := rev.reviews.length`                   | Computes the value with an expression. A calculated feature needs a name.                                                                                                                                                                                 |
| Explicit type | `price: EFloat = f.price`                            | Gives the type of the feature after its name.                                                                                                                                                                                                             |
| Modifiers     | `name [!changeable, id] = rest.name`                 | A list in square brackets after the name sets Ecore flags.                                                                                                                                                                                                |
| Multiplicity  | `sells [2..5] = rest.sells`                          | The modifier list can contain one multiplicity: `?` (0..1), `*` (0..*), `+` (1..*), `n` (exactly n), `n..m` and `n..*`.                                                                                                                                   |
| Subquery      | `offeredDishes = rest.sells create Dish { it.name }` | Creates a class for the values of the expression and lets the feature reference it. The name after `create` is optional and defaults to the name of the source class; the body is optional if a name is given. In the body, `it` is the current instance. |

Details of the rows:

- **Explicit type**: The type is a data type, the name of the class of a query or the name of an implicit class (see [Abstract Classes and Inheritance](#abstract-classes-and-inheritance)). A feature of an abstract class is declared as `name: Type`.
- **Modifiers**: A list in square brackets after the name (and the type) sets Ecore flags: `changeable`, `volatile`, `transient`, `unsettable`, `derived`, `unique`, `ordered`, `containment` (references only) and `id` (attributes only). A `!` in front of a modifier negates it. The list must not be empty.

Names that are keywords of the language are escaped with `^`, see [Keywords](#keywords).

### Kinds of Queries

What a query can contain depends on its kind. Queries inside features (subqueries) are described with the features above.

| Kind           | Example                                    | Rules                                                                                                                                                                                                                                    |
| -------------- | ------------------------------------------ | ---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| Regular        | `from Restaurant rest create Dish { ... }` | Selects instances of a source class, optionally with joins, filters and grouping.                                                                                                                                                        |
| Without source | `create Summary { total := 5 + 7 }`        | Needs a name and a body. Without `from`, it has no joins, filters or grouping and no source instance to copy from, so its features are calculated. Parameters cannot be used in its expressions. The query creates exactly one instance. |
| Abstract       | `abstract Item { name: EString }`          | Has a name, a body of typed feature declarations (no expressions) and no source. Classes that extend it define its features, see [Abstract Classes and Inheritance](#abstract-classes-and-inheritance).                                  |
| Root           | `create root Dashboard { ... }`            | Declares the root class of the view type; a view type has at most one.                                                                                                                                                                   |

Details of the rows:

- **Regular**: The name and the body can be left out: the name defaults to the name of the source class, and a missing body copies all features of the source class. A query with a join or grouping needs a body.
- **Root**: Without `from`, it works like a query without source and creates one instance. With `from`, the query has to select exactly one result (after joins, filters and grouping: one instance, one tuple or one group); otherwise the transformation of the EMF backend fails. See [Implicit Classes and the Root Class](#implicit-classes-and-the-root-class).

### Abstract Classes and Inheritance

```
abstract Item {
    name: EString
}

from extends Food
create Dish extends Item {
    name = name
}
```

NeoJoin supports the usage and definition of inheritance in meta-models. Defining inheritance in the view type covers multiple aspects: `abstract` declares an abstract class without instances and without root reference, while `extends` makes a class inherit from other classes (abstract or concrete) of the view type.

Abstract classes declare features, for which extending classes must define the transformation. An override takes the modifiers and the type of the overridden feature. An explicitly written type must be equal to the type of the overridden feature. The type of an attribute expression must be equal to the type of the overridden feature, while the type of a reference expression can be the same class or a sub class. A class can extend several classes. A feature that is inherited from several of them must come from the same declaration (a common super class), because Ecore does not allow two features with the same name in a class.

`from` and `join` select only the direct instances of the specified source class, while `from extends` and `join extends` also select the instances of its sub classes. As an abstract class has no direct instances, NeoJoin warns about `from` and `join` of an abstract class without `extends`. Subqueries select the instances of their source class and of its sub classes. A query without body copies all features of its source class, including inherited ones:

```
from Restaurant r
join extends Food f
    on r.sells.contains(f)
create Offer {
    restaurant := r.name
    dish := f.name
}

from extends Food
create Dish extends Item
```

A feature with an explicit class type, for example `offers: Item [*] := r.sells`, needs a query that selects the instances the expression returns and whose target class is the explicit type or a sub class of it (here `from extends Food create Dish extends Item`). A `from Food` query selects only direct instances, so values of sub classes of `Food` need a query of their own or a `from extends` query. If several queries that select exactly the class of the value have a target class that is the explicit type or a sub class of it, the assignment is ambiguous and NeoJoin reports an error. The name of an implicit class (see below) can also be used as explicit type, for example `first: Food := r.sells.head` next to a feature that copies `r.sells` (which creates the implicit class `Food`), for values of its source class and of source classes whose implicit class extends it.

Classes that NeoJoin creates implicitly for referenced source classes (see [Implicit Classes and the Root Class](#implicit-classes-and-the-root-class)) select only the direct instances of their source class and are abstract if the source class is abstract. A reference to an instance that no class selects fails during the transformation, so the sub classes of a referenced class must be selected by a query or be referenced themselves. For an abstract source class, an abstract class without source that has its name is used instead of the implicit class. An implicit class keeps the inheritance of its source class: it extends the class of its nearest source super class that a query selects on its own (without joins or grouping), as long as it has an equivalent feature (same name, type and modifiers) for each feature of it. Otherwise NeoJoin warns that the class is not linked. If several classes qualify, the query is ambiguous, and you need an explicit query with `extends`.

*Note that queries do not inherit from each other:* `extends` only specifies inheritance between the classes of the resulting view type. The behavior of a query (source, join, filter, grouping, feature expressions) cannot be inherited, so a class that extends another class still has to define how each of its features is computed. Subqueries cannot declare `extends`, so their classes have no super classes (they can be super classes of other classes).

### Implicit Classes and the Root Class

```
from Restaurant r
create {
    r.name
    r.sells
}
```

A copied or inferred reference to a source class that no query selects, such as `r.sells` to `Food`, creates an *implicit class* with the name of the source class. No other class of the view type may have this name: a query `create Food { ... }`, or a second implicit class `Food` from another meta-model, is an error. Select the source class with a query that names its class differently, for example `from Food create Dish`, to avoid the implicit class. A class must also not have the name of a data type of an imported meta-model or of Ecore: `create Money { ... }` is an error, because the restaurant meta-model has the data type `Money`.

The view type has a root class, named `Root` unless a query declares `create root`. It contains a reference for each class except abstract classes and the root class itself, named after the class with a lowercase first letter and an `s` (`foods` for `Food`). Therefore class names must differ in more than the case of their first letter.

### Keywords

Keywords of the query language are reserved everywhere in a query, including inside expressions, in addition to the
keywords of [Xbase](https://eclipse.dev/Xtext/xtend/documentation/203_xtend_expressions.html). The
[grammar](frontend/language/src/main/xtext/tools/vitruv/neojoin/NeoJoin.xtext) defines the current set. To use a
keyword as the name of a feature, an alias or a method, escape it with `^`, for example Xtend's `join` extension method:

```
from Food f
group by true
create Foods {
    name := f.map[ it.name ].sort.^join("+")
}
```

## Related Repositories

Tools that build on NeoJoin live in separate repositories; all repositories of the project are listed under the [neojoin topic](https://github.com/topics/neojoin) on GitHub.

| Repository                                                                     | Content                                                                                  |
| ------------------------------------------------------------------------------ | ---------------------------------------------------------------------------------------- |
| [NeoJoin-for-VS-Code](https://github.com/vitruv-tools/NeoJoin-for-VS-Code)     | VS Code extension for editing NeoJoin queries; it starts the language server built here. |
| [NeoJoin-TGG-Backend](https://github.com/vitruv-tools/NeoJoin-TGG-Backend)     | Backend based on triple graph grammars for bidirectional, incremental transformations.   |
| [NeoJoin-for-Vitruvius](https://github.com/vitruv-tools/NeoJoin-for-Vitruvius) | Integration of NeoJoin into Vitruvius: generates Java code for the view types.           |

Details of the rows:

- **NeoJoin-for-VS-Code**: The [VS Code](https://code.visualstudio.com/) extension provides syntax highlighting, code completion, and live visualization of the resulting view type. It starts the language server built in this repository.
- **NeoJoin-TGG-Backend**: The backend is based on triple graph grammars (TGGs) for bidirectional and incremental transformations between models and views, using [eMoflon::Neo](https://github.com/eMoflon/emoflon-neo) and [Neo4j](https://neo4j.com/). It is used through its Java API and is not available in the CLI.
- **NeoJoin-for-Vitruvius**: The integration into [Vitruvius](https://github.com/vitruv-tools/Vitruv) generates Java code for the view types of NeoJoin queries and supports their use in change propagation specifications.

## Usage

NeoJoin comes with two frontends. The first frontend is the language server (LSP), which provides IDE support and view type visualization to editor extensions. The second frontend is the CLI, which provides commands for generating the view type, as well as executing the model-level transformations with the unidirectional, state-based EMF backend of this repository. Backends that build on the AQR, such as the TGG backend for bidirectional, incremental model-level transformations, are used through their Java API and are not available in the CLI (see [Backends](docs/architecture.md#backends)).

The CLI executable and the language server can be downloaded from the build results of the last [successful nightly builds](https://github.com/vitruv-tools/NeoJoin/actions/workflows/ci.yml?query=branch%3Amain+event%3Aschedule+is%3Asuccess).

### Requirements

To run the CLI:

* JDK 21+

To run the language server:

* JDK 21+
* [Graphviz](https://plantuml.com/graphviz-dot) *(for the view type visualization)*
* The PlantUML jar (`plantuml-<version>.jar` from the [PlantUML releases](https://github.com/plantuml/plantuml/releases)) *(for the view type visualization)*

### Command Line Interface

```
Usage: neojoin [-hV] -m=MODEL-PATH [-g=OUTPUT] [-i=MODEL-PATH -t=OUTPUT
               [-p=PARAMS[,PARAMS...]]...] QUERY
      QUERY                Path to the query file.
  -h, --help               Show this help message and exit.
  -m, --meta-model-path=MODEL-PATH
                           Model path (see below) to find referenced
                             meta-models (.ecore).
  -V, --version            Print version information and exit.
Generate the meta-model:
  -g, --generate=OUTPUT    Generate the meta-model and write it to the given
                             output file or directory.
Transform the input models:
  -i, --instance-model-path=MODEL-PATH
                           Model path (see below) to find instance models (.
                             xmi).
  -p, --parameters=PARAMS[,PARAMS...]
                           Query parameters as comma-separated name=value
                             pairs. Supported Scalar Types: EString, EInt,
                             EDouble, EBoolean, ELong and EFloat. Strings with
                             spaces have to be quoted. For EClass/EList
                             parameters the value is a path to an XMI file.
                             Example: -p featureName=Navigation,
                             activeFeatures=config.xmi
  -t, --transform=OUTPUT   Transform the input models based on the query and
                             write the result to the given output file or
                             directory.

Model Path
  A semicolon separated list of paths to search for models
  used in the options --meta-model-path and --instance-model-path.
  Examples:
  - Linux: /path/to/directory;/path/to/file.ecore
  - Windows: C:\path\to\directory;C:/path/to/file.ecore
```

*Note: `QUERY` and `OUTPUT`s need to be specified with regular paths, for example `/x/y/z` or `./x/y`.*

Without `-g` and `-t`, the CLI only parses and validates the query and prints the issues. An `OUTPUT` that is a directory receives a file named after the query file (`<query>.ecore` for the generated meta-model, `<query>.xmi` for the transformed instance model). Issues are printed to the standard error output. The CLI exits with code 0 on success, with code 2 if the command line is invalid (an unknown option, a missing argument or a malformed `-p` value; picocli sets it), and with code 1 if the query has errors, if loading models, resolving parameters or writing the output fails, or if the transformation fails, for example because a root query with `from` does not select exactly one instance. Errors in the generated meta-model are printed and do not change the exit code. The generated instance model is validated against the generated meta-model; failures are printed as warnings and do not change the exit code.

A model path entry is a file, a directory (searched recursively) or a `.jar` archive. Models on a model path that cannot be used are skipped with a warning: entries that do not exist or are invalid, files with another extension, files that cannot be loaded, meta-models that reference meta-models that are not on the path, meta-models with a feature without a type or a data type without an instance class, several meta-models with the same namespace URI, and instance models of meta-models that are not on the meta-model path. A copy of a globally registered meta-model such as Ecore is replaced by the global one. Several instance models of one meta-model are an error, also if some of them cannot be loaded, and the CLI does not transform.

### Language Server

The language server provides IDE support through the language server protocol (LSP) to editor extensions such as [NeoJoin-for-VS-Code](https://github.com/vitruv-tools/NeoJoin-for-VS-Code), which starts it. It communicates over standard input and output. Besides the standard Xtext features (diagnostics, code completion, document symbols), it supports:

* go to definition for classes and features of imported meta-models, which opens the element in its `.ecore` file
* find references of elements of a query, for example all uses of an alias
* generation of the view type of a query (request `viewtype`)
* visualization of the view type and its source meta-models in three modes: all classes (`Full`), the classes of the view type and the source classes they are created from (`Referenced`), and selected classes of the view type with their source classes (`Selected`)

The command line options of the language server, the PlantUML setup and the internals are described in [Architecture](docs/architecture.md#language-server); which editor features are available and how they are used is described in the repository of the editor extension.

### Conformance Validation

A view type often has to fit a meta-model that exists outside the query, for example because a tool that consumes the view was written against it. A query can name such a *reference meta-model* with the optional `conforms to` clause:

```
export foodview to "https://food.example.com/"
conforms to "https://food-reference.example.com/"
import "https://pizza.example.com/"

from Pizza create Food { type := "pizza" }
```

Whenever the clause is present, NeoJoin generates the view type, compares it against the reference with [EMF Compare](https://eclipse.dev/emfcompare/), and evaluates every structural difference against a catalogue of rules. Each rule decides whether the difference it matches leaves the conformance relation intact, breaks it in a way the query can repair, or breaks it in a way that requires a change to the reference meta-model. The reference meta-model has to be on the meta-model path, otherwise the query has an error. Violations are reported as errors on the `conforms to` clause, so they appear in the editor while the query is written. The check is skipped while the query has syntax or reference errors. Without the clause, nothing changes and no check runs.

Which differences count as a violation depends on the strictness:

| Strictness    | Requirement                                                                                                                       |
| ------------- | --------------------------------------------------------------------------------------------------------------------------------- |
| `SUBTYPE`     | The view type has to be usable wherever the reference is expected. Additional structure in the view type is accepted. *(default)* |
| `EXACT_MATCH` | The view type has to reproduce the reference exactly, so every difference that one of the rules covers is reported.               |

Not every difference is covered by a rule. Moves and changes to the package name, `nsURI` or `nsPrefix` are always ignored, and differences that no rule matches (for example changes to `ordered`, `derived` or `changeable`, or annotations) produce no violation under either strictness. A renamed element counts as a deletion plus an addition: under `SUBTYPE` the deletion is reported only if the element is mandatory in the reference, under `EXACT_MATCH` both are reported.

The strictness is selected per view type with the optional `strict` keyword. A plain `conforms to` clause uses `SUBTYPE`, while `strict conforms to` uses `EXACT_MATCH`:

```
export foodview to "https://food.example.com/"
strict conforms to "https://food-reference.example.com/"
import "https://pizza.example.com/"

from Pizza create Food { type := "pizza" }
```

The rules and their categories are documented in [Conformance Validation](docs/conformance-validation.md).

## Repository Structure

| **Module** / Package     | Description                                                                                                           |
| ------------------------ | --------------------------------------------------------------------------------------------------------------------- |
| docs                     | Project documentation                                                                                                 |
| **backend-emf**          | EMF backend (artifact `transformation.emf`): transformation engine to derive instances of the view based on the query |
| **bom**                  | Versions of the libraries that the NeoJoin artifacts bring along, for this repository and the ones that build on it   |
| **common**               | Generic helpers shared by the modules that need them (assertions, pairs, EMF utilities)                               |
| **expression-parser**    | Parser for the reference expressions of features, for all backends (used by the TGG backend)                          |
| **conformancevalidator** | Rule-based check whether a generated view type conforms to a reference meta-model                                     |
| frontend/**cli**         | CLI interface to execute meta-model generation and instance model transformation                                      |
| frontend/**ide**         | IDE support via language server protocol (LSP)                                                                        |
| frontend/**language**    | Main language implementation and meta-model generator                                                                 |
| **model**                | Abstract query representation (AQR)                                                                                   |
| **test-resources**       | Meta-models and instance models shared by the tests of several modules                                                |

## Documentation

* [Tutorial](tutorial/readme.md) introduces NeoJoin step by step: the setup of the VS Code extension and the CLI, the background, and two example queries with their models.
* [Architecture](docs/architecture.md) describes the components, the backends, the language server and how models are loaded.
* [Development](docs/development.md) describes the build, module constraints, conventions, CI, dependencies and related repositories.
* [Testing](docs/testing.md) describes the test conventions of each module.
* [Jar Metadata and Licenses](docs/jar-metadata-and-licenses.md) describes the license files, module names and third-party notices in the jars, and what to do when a dependency is added to the CLI or the language server.
* [Conformance Validation](docs/conformance-validation.md) explains how a view type is checked against a reference meta-model and lists the rules.

## Build

### Requirements

* JDK 21+

### Maven Projects

```sh
# either: re-generate and compile the code
./mvnw clean compile
# or: skip the generation, compile the code and run the tests
./mvnw test -P skip-code-generation
# or: package everything to JAR files
./mvnw verify
```

We use [SonarQube](https://sonarcloud.io/project/overview?id=vitruv-tools_NeoJoin) to analyze our Maven projects.

### Code Style

The code style is checked with [Checkstyle](https://checkstyle.org/) (`checkstyle.xml`). The check is optional and part of the Maven profile `checkstyle`, which prints violations as warnings and does not fail the build. There are two ways to run it:

```sh
# only the style check (fast)
./mvnw checkstyle:check@validate -P checkstyle
# or: as part of the whole build
./mvnw verify -P checkstyle
```

Use the first command to check only the style. It runs the execution `validate` directly instead of the Maven phase `validate`, because that phase would also run the enforcer rules, which resolve all dependencies. Add `-Dcheckstyle.severity=error` to print the violations as errors and fail the build at the first module with violations. The CI job `Checkstyle` checks all modules and fails while there are violations.

Commits that only change the formatting of the code are listed in `.git-blame-ignore-revs`, so that `git blame` skips them. GitHub applies the file automatically; locally, run `git config blame.ignoreRevsFile .git-blame-ignore-revs` once.

### Notes

* Xtext heavily uses generated classes which means that opening this repository in a Java IDE after cloning will look like a christmas tree. Run `./mvnw compile` to generate all missing classes. To improve compile times afterwards you can skip re-generation of classes by activating the maven profile `skip-code-generation`.

## Used Technology

* [EMF](https://eclipse.dev/emf/) as modeling framework
* [Xtext](https://eclipse.dev/Xtext/) as DSL framework
* [Xbase](https://eclipse.dev/Xtext/documentation/305_xbase.html) as embedded expression language
