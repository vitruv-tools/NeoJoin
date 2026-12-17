# NeoJoin: A Short Tutorial & Introduction

*Maxime Rambaud*

## 1 Introduction

Imagine you are the director of a large company, with multiple departments working on the development of the same product (e.g. a car). Each developing team has its own model of the developed product. As a director you wish to have an overview of multiple parameters, with no team having all information, which requires you to combine that information from different sources. NeoJoin addresses this exact problem [[2]](#references). Given many different models of one system, NeoJoin provides a SQL-like language that allows to easily create custom, new views of the same system.

This tutorial gives an overview of the view definition language NeoJoin and shows how to set up and use it. It is meant for anyone seeking to understand the overall concept of NeoJoin, while experimenting with it and without going into too much detail. It does not give a complete or formal introduction of the language and the underlying concepts. For that, we refer to the papers of König et al. which develop and formally introduce NeoJoin [[2, 3, 4]](#references).

### 1.1 Outline

[Chapter 2](#2-setup) describes how to install NeoJoin and its VS Code extension on Linux, Windows and macOS. [Chapter 3](#3-background) introduces the terminology needed to follow the tutorial and gives an overview of the idea behind NeoJoin. [Chapter 4](#4-eclipse-modeling-framework) introduces the Eclipse Modeling Framework, which NeoJoin uses to represent models. [Chapter 5](#5-neojoin-syntax) explains the syntax of NeoJoin using an example query. [Chapter 6](#6-restaurant-example) goes through the provided example query step by step, from the source models to the generated view. [Chapter 7](#7-car-example) presents a larger example with three source models, which uses more constructs of NeoJoin.

All files of the examples (meta-models, models and queries) are provided with this tutorial: the restaurant example in the folder [`restaurant`](restaurant), the car example in the folder [`car`](car).

## 2 Setup

This chapter provides a step-by-step guide on how to install NeoJoin and all required dependencies. First, we explain how to install the necessary software: Java version 21 or newer, Graphviz, PlantUML and Visual Studio Code. [Section 2.1](#21-linux) provides this guide for Linux, [Section 2.2](#22-windows) for Windows and [Section 2.3](#23-macos) for macOS. Afterwards, we explain how to download NeoJoin, its VS Code extension and the files of this tutorial ([Section 2.4](#24-setup-neojoin)).

### 2.1 Linux

The provided commands assume a Debian-based system with `apt` as package manager. However, the packages used can also be installed with a variety of other package managers.

To run NeoJoin and the VS Code extension, we need: (1) Java version 21 or newer, (2) Graphviz and (3) PlantUML. We assume that `curl` and `git` are already installed. If not, install them using `apt-get install`. We install Java and Graphviz using `apt`:

```sh
sudo apt update
sudo apt install openjdk-21-jdk graphviz
```

The visualization uses PlantUML, which we install next. We download it with the following command. Note that `<filepath>` must be replaced by an existing path. We recommend using a new directory which we will later also use for NeoJoin.

```sh
curl -L -o ~/<filepath>/plantuml.jar https://github.com/plantuml/plantuml/releases/latest/download/plantuml.jar
```

Install Visual Studio Code if it is not already on your machine. The simplest way is to use `snap`:

```sh
sudo snap install code --classic
```

Finally, we check that all installations were successful. Note that `java --version` must show version 21 or newer:

```sh
java --version
dot --version
code --version
```

### 2.2 Windows

On Windows, the same three packages as on Linux are required: Java version 21 or newer, Graphviz and PlantUML. Except for PlantUML, all of them can be installed using a graphical interface. For simplicity, we still provide the terminal commands.

In addition, we need Git, which is usually not installed on Windows by default. To install Java, Graphviz, Git and (if necessary) Visual Studio Code, open PowerShell as administrator and run:

```powershell
winget install EclipseAdoptium.Temurin.21.JDK
winget install Graphviz.Graphviz
winget install Git.Git
winget install Microsoft.VisualStudioCode
```

PlantUML is installed with the following command, where `<path>` has to be replaced by a valid existing path. We recommend using a new directory which can later be used for the NeoJoin installation.

```powershell
Invoke-WebRequest https://github.com/plantuml/plantuml/releases/latest/download/plantuml.jar -OutFile C:\<path>\plantuml.jar
```

Next, we add Graphviz to the `PATH`, since it does not add itself. We do this in a second, non-admin PowerShell window:

```powershell
[Environment]::SetEnvironmentVariable("Path", [Environment]::GetEnvironmentVariable("Path","User") + ";C:\Program Files\Graphviz\bin", "User")
```

The change to the `PATH` only takes effect in new terminal windows, so open a new PowerShell window afterwards.

Finally, we check that all installations were successful. Note that `java --version` must show version 21 or newer:

```powershell
java --version
git --version
dot --version
code --version
```

### 2.3 macOS

On macOS, we install the same packages as on Linux with [Homebrew](https://brew.sh): Java version 21 or newer, Graphviz, PlantUML and (if necessary) Visual Studio Code. `git` is part of the Xcode Command Line Tools, which macOS offers to install when `git` is used for the first time.

```sh
brew install --cask temurin@21
brew install graphviz
brew install --cask visual-studio-code
```

PlantUML is downloaded as on Linux, where `<filepath>` must be replaced by an existing path:

```sh
curl -L -o ~/<filepath>/plantuml.jar https://github.com/plantuml/plantuml/releases/latest/download/plantuml.jar
```

Finally, we check that all installations were successful. Note that `java --version` must show version 21 or newer:

```sh
java --version
git --version
dot --version
```

On all three systems, make sure that no older Java version takes precedence over the installed one. The VS Code extension uses the setting `neojoin.javaPath` if it is set, otherwise `bin/java` of `JAVA_HOME`, otherwise `java` from the `PATH`.

### 2.4 Setup NeoJoin

In this section we describe how to download NeoJoin and its VS Code extension, and how to open the files of this tutorial in VS Code. The steps are the same on all systems.

#### Download NeoJoin and the VS Code Extension

NeoJoin and its VS Code extension are not published in a marketplace yet. Instead, both are built every night, and the results can be downloaded from the nightly builds on GitHub. Downloading them requires a (free) GitHub account.

1. Open the [nightly builds of NeoJoin](https://github.com/vitruv-tools/NeoJoin/actions/workflows/ci.yml?query=branch%3Amain+event%3Aschedule+is%3Asuccess), select the most recent run and download the artifact `cli-and-ide` at the bottom of the page. Unzip it into the directory created before. It contains the command line interface (CLI) `tools.vitruv.neojoin.frontend.cli.jar`, which we use in [Chapter 6](#6-restaurant-example), and the language server `tools.vitruv.neojoin.frontend.ide.jar`, which we do not need separately, because the VS Code extension contains it.
2. Open the [nightly builds of the VS Code extension](https://github.com/vitruv-tools/NeoJoin-for-VS-Code/actions/workflows/ci.yml?query=branch%3Amain+event%3Aschedule+is%3Asuccess), select the most recent run and download the artifact `neojoin.vsix`. Unzip it; it contains the file `neojoin.vsix`.

#### Setup in VS Code

Start Visual Studio Code and open the **Extensions** view (<kbd>Ctrl</kbd>+<kbd>Shift</kbd>+<kbd>X</kbd>). Click on the three dots (**...**) at the top of the view, select **Install from VSIX...** and choose the file `neojoin.vsix`.

The visualization needs the path to PlantUML. Open the command palette with <kbd>Ctrl</kbd>+<kbd>Shift</kbd>+<kbd>P</kbd>. Then type **Preferences: Open User Settings (JSON)** to open the settings file. Add the following entry inside the braces and replace the path with the actual path to the `plantuml.jar` downloaded before:

```json
"neojoin.plantUmlJarPath": "<pathToPlantUML>/plantuml.jar"
```

On Windows, use forward slashes in this path (e.g. `C:/dev/...`), since single backslashes are not valid in JSON.

#### Open the Tutorial

The files of this tutorial are part of the NeoJoin repository. We clone it into the directory created before:

```sh
cd <pathToNewDir>
git clone https://github.com/vitruv-tools/NeoJoin.git
```

In VS Code, open the folder `NeoJoin/tutorial` with **File > Open Folder...**. If asked, select that you trust the authors, as otherwise the extension cannot run. The extension searches the opened folder for meta-models, so the meta-models of both examples are found without further settings.

To test that everything works, open the file [`restaurant/restaurants.nj`](restaurant/restaurants.nj), shown in Listing 1. It is the example query from the readme of the NeoJoin repository. The query should only test the setup. Further explanation is provided in [Chapter 5](#5-neojoin-syntax) and [Chapter 6](#6-restaurant-example).

*Listing 1: Restaurant example ([`restaurant/restaurants.nj`](restaurant/restaurants.nj)) from the readme.*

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

After opening the file, syntax highlighting should be active and no errors reported. The language server needs a few seconds to start. As a final step to confirm that the setup succeeded, open the visualization with <kbd>Ctrl</kbd>+<kbd>Shift</kbd>+<kbd>P</kbd> and type **Show Query Visualization**. It shows the resulting view type next to the query (Figure 1).

![The test query and its visualization in VS Code](images/vscode-visualization.png)

*Figure 1: The test query and its visualization in VS Code.*

## 3 Background

Before using NeoJoin, this chapter introduces the necessary terminology and the idea behind NeoJoin.

### 3.1 Terminology

In this section, we introduce some terms from model-driven development that are important for understanding NeoJoin.

**System**: A real system, such as a car, a complex piece of software, or a smart home device as in the example in [[2]](#references). A real-life system usually has a variety of aspects, which make it unfeasible to completely model it.

**Model**: An abstraction of a system for a specific purpose. A model contains only the information relevant to that purpose. For example, an engineer might model a car through its position, fuel tank and engine. A sales manager, interested in other aspects, might model the same car through its price, color and equipment.

**Meta-model**: Describes the structure of a model. It defines how a model can look like. E.g., which attributes it has and how they are related. An analogy coming from a programmer's point of view is to consider meta-models as a class and a model as an instance of that class. For example, for a meta-model stating that a car has a price and a color, a model describing a red car that costs 30,000 € would follow it. We say that a model *conforms* to its meta-model.

**Heterogeneous models**: Models are heterogeneous if they conform to different meta-models but describe overlapping parts of the same system. In our example, the engineering model and the sales model both describe the same car, but with different meta-models.

**View**: A model that is derived from one or more models, then called *source models*, and contains exactly the information needed for a specific task. For instance, a car dealer might want to see the price from the sales model together with the fuel consumption from the engineering model. Neither source model contains this combination on its own.

**View type**: The meta-model of a view. It describes the structure of a view without containing concrete data. In the previous example, the view type would state that a car in the view has a price and a fuel consumption.

**View definition**: A description of how a view is built from its source models. In NeoJoin, a view definition consists of queries, written in a syntax similar to SQL. It defines both the view type and how the data from the source models is transferred into the view.

**Model transformation**: The process that turns models into other models, here the source models into the view. A transformation is *bidirectional* if changes can also be transferred back from the view to the source models. It is *incremental* if only the changed parts are updated instead of rebuilding the whole view.

![Left: a system and different models of it. Right: models conform to their meta-models, view types are derived from meta-models and views are derived from models.](images/terminology.png)

*Figure 2: Left: a system and different models of it. Right: models conform to their meta-models, view types are derived from meta-models and views are derived from models. Icons: [Font Awesome Free](https://fontawesome.com), SIL OFL 1.1.*

### 3.2 The Idea of NeoJoin

NeoJoin links together the concepts introduced above. It is a language for writing *view definitions*, given a set of *heterogeneous meta-models*. From a view definition, NeoJoin can then generate the *view type*. Following that, it can then automatically create *views* for given *source models*.

As described in the introduction, an overview that combines information from several source models, i.e. a view, is often required. When constructing such a view one would like to meet the following requirements, based on [[2]](#references):

- **Simple definition:** Defining and understanding which information a view contains should be simple. This requirement enables the use for developers without a background in model-driven development, therefore increasing usability.
- **Views on demand:** Tasks change during development, so not every view can be planned in advance. Developers should be able to define new views when they need them and regenerate them whenever the source models change.
- **Propagation of changes:** Changes made in a view should be transferable back to the source models and changes in the source models should update the view. Only the affected parts should be updated, without rebuilding the whole view.
- **Traceability:** It should be possible to tell which elements of the source models a view element was derived from. This is needed to propagate changes correctly and helps in understanding unexpected results.

NeoJoin is built to meet these requirements. It provides a query language similar to SQL. A view definition is written as queries that select elements from different source models, join them (for example by a shared ID), filter them by conditions and rename or calculate attributes. For example, a query could combine each car in the sales model with the car of the same number in the engineering model, keep only cars under 40,000 € and add a price including tax. NeoJoin creates the view type from the queries, so it does not have to be defined separately. Views are therefore easy to create, can be regenerated at any time and defined during development.

Furthermore, NeoJoin can propagate changes between source models and views in both directions to keep them consistent. For example, correcting a car's price in the dealer view also changes it in the sales model. The tools used in this tutorial (the VS Code extension and the CLI) use NeoJoin's EMF backend, which generates views in one direction only and records no traces. Two further tools cover the other requirements, but are beyond the scope of this tutorial: the [TGG backend](https://github.com/vitruv-tools/NeoJoin-TGG-Backend) supports bidirectional and incremental transformations and records correspondences between source and view elements, and [NeoJoin for Vitruvius](https://github.com/vitruv-tools/NeoJoin-for-Vitruvius) generates view types for the Vitruvius framework, whose views record which source objects each view object comes from and can carry changes back to the source models.

## 4 Eclipse Modeling Framework

NeoJoin uses the [Eclipse Modeling Framework](https://eclipse.dev/emf/) (EMF) to represent and store models and meta-models. EMF is a widely used Java framework for modeling. Its meta-models are similar to UML class diagrams. EMF stores data in XML format.

Meta-models, typically stored in `.ecore` files, contain a package (`EPackage`) with a name and a unique identifier, the namespace URI (`nsURI`). The package contains the following elements:

- `EClass`: A class with a name, which can contain attributes and references.
- `EAttribute`: An attribute of a class, with a name and a type.
- `EDataType`: The type of an attribute, e.g. `EInt`, `EFloat` or `EString`, which correspond to the Java types `int`, `float` and `String`.
- `EEnum`: A data type with a fixed set of values (literals), e.g. `FOOD` and `DRINK`.
- `EReference`: A relation between classes. E.g., a reference can be a containment, meaning the referenced objects are part of the referencing object.

Models, typically stored in `.xmi` files, contain objects that conform to a meta-model. The meta-model is referenced by its namespace URI. Each XML element represents an object, i.e. an instance of a class from the meta-model and its XML attributes are the object's attribute values. Contained objects are nested inside their container. References to other objects are stored as paths.

**Example**: The following code shows a shortened version of [`restaurant.ecore`](restaurant/models/restaurant.ecore), the restaurant meta-model from the example, which we use again in [Chapter 6](#6-restaurant-example):

```xml
<ecore:EPackage name="restaurant" nsURI="http://vitruv.tools/models/restaurant" ...>
  <eClassifiers xsi:type="ecore:EClass" name="Restaurant">
    <eStructuralFeatures xsi:type="ecore:EAttribute" name="name"
      eType="ecore:EDataType http://www.eclipse.org/emf/2002/Ecore#//EString"/>
    <eStructuralFeatures xsi:type="ecore:EReference" name="sells"
      upperBound="-1" eType="#//Food"/>
    <!-- further attributes -->
  </eClassifiers>
  <eClassifiers xsi:type="ecore:EClass" name="Food"> <!-- ... --> </eClassifiers>
  <eClassifiers xsi:type="ecore:EClass" name="Store">
    <eStructuralFeatures xsi:type="ecore:EReference" name="restaurants"
      upperBound="-1" eType="#//Restaurant" containment="true"/>
    <!-- ... -->
  </eClassifiers>
</ecore:EPackage>
```

A matching model ([`restaurants.xmi`](restaurant/instances/restaurants.xmi)) contains a `Store` with its restaurants and foods. The reference `sells` is stored as a list of paths, e.g. `//@foods.0` for the first food in the store:

```xml
<restaurant:Store xmlns:restaurant="http://vitruv.tools/models/restaurant" ...>
  <restaurants name="Pizzeria Toni" address="Pizza Town"
    sells="//@foods.0 //@foods.1" numEmployees="3" dailyRevenue="5000.0"/>
  <!-- ... -->
  <foods name="Pizza Margherita" price="7.0"/>
  <foods name="Fanta" price="5.0" type="DRINK"/>
  <!-- ... -->
</restaurant:Store>
```

## 5 NeoJoin Syntax

A NeoJoin view definition is written as a set of queries similar to SQL and typically saved in a `.nj` file. A view definition consists of a header and one or more queries.

The *header* names the view type and lists the source meta-models. For instance, see the first lines of Listing 1 in [Section 2.4](#24-setup-neojoin).

`export` defines the name and URI of the view type that will be generated. In the restaurant example, the view type is called `reviewedrestaurants` and gets the URI `http://vitruv.tools/models/reviewedrestaurant`. `import` defines the source meta-models by their namespace URI, in this case the restaurant meta-model and the review page meta-model. An import can also be given an alias with `as`.

Each query then defines one class of the view type. A query consists of the following elements:

| Syntax                                   | Meaning                                                                                                      |
| ---------------------------------------- | ------------------------------------------------------------------------------------------------------------ |
| `from <Class> <alias>`                   | Selects all objects of a source class                                                                        |
| `join <Class> <alias> using <attribute>` | Pairs them with objects of another class that have the same attribute value (details below)                  |
| `where <condition>`                      | Keeps only objects that meet the condition (optional)                                                        |
| `group by <expression>`                  | Combines objects with the same value into one view object (optional)                                         |
| `create <Name> { ... }`                  | Defines the target class and its features                                                                    |
| Inside `create`:                         |                                                                                                              |
| `<alias>.<feature>`                      | Copies a feature                                                                                             |
| `<newName> = <alias>.<feature>`          | Copies a feature under a new name                                                                            |
| `<newName> := <expression>`              | Calculates a new value                                                                                       |
| `it`                                     | Refers to the current element inside a subquery or an expression in square brackets, e.g. `avg[ it.rating ]` |

Details of the `join` row: use `on <condition>` for any condition, `with <alias> using <attribute>` to compare with a specific, previously selected class, and `left join` to keep objects without a partner.

References can be copied just like attributes. Appending `create` to a reference defines the view class for the referenced objects directly in place. Conditions and calculations are written in the [Xbase expression language](https://eclipse.dev/Xtext/xtend/documentation/203_xtend_expressions.html), a language similar to Java. An expression in square brackets, such as `[ it.rating ]`, is an Xbase lambda expression with the implicit parameter `it`.

In expressions, the functions of the Xbase library can be called on lists, for example `filterNull` and `size` from [`IterableExtensions`](https://javadoc.io/doc/org.eclipse.xtext/org.eclipse.xtext.xbase.lib/latest/org/eclipse/xtext/xbase/lib/IterableExtensions.html). In addition, NeoJoin provides the aggregation functions `sum` and `avg` (of a list of numbers, or of the numbers that a lambda expression selects, as in `avg[ it.rating ]`), `min` and `max` (of the numbers that a lambda expression selects), `same` (the value that all elements of a list have in common, an error if they differ) and `single` (the only element of a list, an error otherwise). They are defined in the [extensions of the language](../frontend/language/src/main/java/tools/vitruv/neojoin/jvmmodel/extensions).

An example query is the one in Listing 1. Following the syntax defined above, this query joins each restaurant from the restaurant model with the review page of the same name from the review page model. It keeps only restaurants with more than three reviews. For each of them, it creates a `ReviewedRestaurant` that has:

- the restaurant's name, copied
- its foods, renamed to `offeredDishes`, with each food becoming a `Dish` with a name and price
- the average rating, calculated from all reviews
- the number of reviews, calculated from the review page

In Figure 4 we can see the resulting view type.

## 6 Restaurant Example

In this chapter, we go through the restaurant example from the readme of the NeoJoin repository [[1]](#references). Its files are in the folder [`restaurant`](restaurant).

### 6.1 The Source Models

We are given two meta-models, shown in Figure 3. The first (Figure 3a) is the meta-model of a hypothetical restaurant. A restaurant has a name, an address, a number of employees and a daily revenue and it sells several foods, also having various attributes. The class `Store` serves as the root of a model and contains all restaurants and foods.

The second meta-model (Figure 3b) describes a hypothetical review website. A restaurant can have a review page with a name and a list of reviews. Each review is written by a user and has a rating. Again, `Store` serves as the root and contains all review pages and reviews.

The two meta-models are independent of each other. The only connection between them is that a review page has the same name as the restaurant it belongs to.

![(a) Restaurant meta-model, (b) Review page meta-model](images/restaurant-meta-models.png)

*Figure 3: Source meta-models of the restaurant example: (a) restaurant meta-model ([`restaurant.ecore`](restaurant/models/restaurant.ecore)), (b) review page meta-model ([`reviewpage.ecore`](restaurant/models/reviewpage.ecore)).*

### 6.2 Create the View Type

Next, we assume that, given a set of restaurant models and review models, we are interested in an overview of well-reviewed restaurants. For each restaurant, we would like to know the dishes it offers, the average rating and the number of reviews. This information is split across the models, so we define the view using NeoJoin, with the view definition from Listing 1. The query joins each restaurant with the review page of the same name and keeps only restaurants with more than three reviews. For each of them, it creates a `ReviewedRestaurant` with:

- the restaurant's name
- its foods as `Dish` objects with name and price
- the average rating and the number of reviews, both calculated from the review page

### 6.3 Visualize the Query

With the command **Show Query Visualization**, VS Code shows the resulting view type next to the query (Figure 4). It consists of two classes:

- `ReviewedRestaurant` with the attributes `name`, `avgRating` and `numReviews`
- `Dish` with `name` and `price`, connected to `ReviewedRestaurant` by the reference `offeredDishes`

In addition, NeoJoin generates a class `Root`, which contains all objects of the view. Its references are named after the classes, with a lowercase first letter and an appended `s`, e.g. `reviewedRestaurants` and `dishs`. The diagram also shows the source classes; the dashed arrows show from which source classes each class of the view type is derived. The diagram updates while the query is edited, so changes to the query can be checked immediately.

![Visualization of the view type in VS Code](images/restaurant-visualization.png)

*Figure 4: Visualization of the view type in VS Code.*

### 6.4 Generate the View Type and the View

Using the command **Generate View Type** we can save the view type as an `.ecore` file next to the query (`restaurants.nj.ecore`). It can be later visualized, e.g. using Eclipse. Alternatively, the CLI downloaded in [Section 2.4](#24-setup-neojoin) generates it with the option `-g`. The option `-m` gives the folder containing the source meta-models. In the folder `restaurant` of the tutorial, run:

```sh
java -jar <pathToCLI>/tools.vitruv.neojoin.frontend.cli.jar -m models -g restaurants.nj.ecore restaurants.nj
```

The view itself can currently only be generated with the CLI. The option `-i` gives the folder containing the source models and `-t` gives the output file:

```sh
java -jar <pathToCLI>/tools.vitruv.neojoin.frontend.cli.jar -m models -i instances -t restaurants.xmi restaurants.nj
```

The meta-models of the restaurant example are located in the folder [`restaurant/models`](restaurant/models) and the models in [`restaurant/instances`](restaurant/instances). Table 1 shows the source models and Table 2 the resulting view. Since no restaurant in these models has more than three reviews, the view of the query above would contain no `ReviewedRestaurant`, only the three dishes, so we changed the filter to `rev.reviews.length > 1` for this result. The dish *Maultaschen* appears in the view although *Brauhaus* is filtered out, because the subquery creates a `Dish` for every food of the source model, while only the reference `offeredDishes` depends on the filter.

*Table 1: Source models of the restaurant example.*

Restaurant model, `Restaurant`:

| name          | ... | sells                   |
| ------------- | --- | ----------------------- |
| Pizzeria Toni | ... | Pizza Margherita, Fanta |
| Brauhaus      | ... | Maultaschen, Fanta      |

Restaurant model, `Food`:

| name             | price (€) | type  |
| ---------------- | --------: | ----- |
| Pizza Margherita | 7.00      | FOOD  |
| Fanta            | 5.00      | DRINK |
| Maultaschen      | 8.00      | FOOD  |

Review model, `ReviewPage`:

| name          | reviews             |
| ------------- | ------------------- |
| Pizzeria Toni | Fritz (P), Hans (P) |
| Brauhaus      | Peter (D)           |

Review model, `Review`:

| user      | rating |
| --------- | -----: |
| Fritz (P) | 5      |
| Hans (P)  | 2      |
| Peter (D) | 3      |

*Table 2: Resulting view of the restaurant example with the filter `rev.reviews.length > 1`.*

`ReviewedRestaurant`:

| name          | offeredDishes           | avgRating | numReviews |
| ------------- | ----------------------- | --------: | ---------: |
| Pizzeria Toni | Pizza Margherita, Fanta | 3.5       | 2          |

`Dish`:

| name             | price (€) |
| ---------------- | --------: |
| Pizza Margherita | 7.00      |
| Fanta            | 5.00      |
| Maultaschen      | 8.00      |

## 7 Car Example

In this chapter, we consider our own, slightly larger example around a car manufacturer, picking up the car from [Chapter 3](#3-background). Assume three departments work with data about the same cars:

- the sales department sells them through its dealerships
- the engineering department develops them
- the workshop services them

Each department keeps its own model with the information it needs. A car dealer, however, needs information from all three. When advising a customer, the dealer wants to know a car's price, its fuel consumption and engine and how much its servicing has cost so far. In the following, we create a view for this dealer. All files of this example (meta-models, models and query) are in the folder [`car`](car).

### 7.1 The Source Models

The example consists of three meta-models, shown in Figure 5.

The sales meta-model (`cardealer`, Figure 5a) describes the cars offered by a dealership. Each car has a product number, a model name, a price and a color.

The engineering meta-model (`carengineering`, Figure 5b) describes the technical side. Each car has a serial number, a fuel consumption and exactly one engine. An engine has a code, a power output in kW and a fuel type (`PETROL`, `DIESEL` or `ELECTRIC`). Several cars can share the same engine.

The service meta-model (`carservice`, Figure 5c) records the services carried out by the workshop. Each service record contains the serial number of the serviced car, the mileage at the time of the service and its cost.

Sales and engineering identify the same car by different attributes, the product number and the serial number, which have the same value. The workshop uses the serial number from engineering. Both the sales and the engineering meta-model contain a class called `Car`.

![(a) cardealer, (b) carengineering, (c) carservice](images/car-meta-models.png)

*Figure 5: Source meta-models for the car example: (a) [`cardealer`](car/models/cardealer.ecore), (b) [`carengineering`](car/models/carengineering.ecore), (c) [`carservice`](car/models/carservice.ecore).*

The models contain four cars in sales, three of which also exist in engineering, two engines and three service records.

### 7.2 Create the View Type

The dealer view consists of three classes:

- `DealerCar` combines the sales and engineering information of a car, adds the price including tax and references the car's engine.
- `EngineInfo` describes an engine.
- `ServiceSummary` shows for each car how many services it had and their total cost, including cars that haven't been serviced yet.

We define the view with the three queries shown in Listing 2. Since both source meta-models contain a class `Car`, the imports are given aliases. Classes are then referred to with the alias, e.g. `sales.Car`.

**First query (`DealerCar`):** joins each car from sales with the car from engineering whose serial number matches the product number. Because the two attributes have different names, the join condition uses `on`. Cars that don't exist in both models don't appear in the view. The query copies, renames and calculates attributes as in the restaurant example; for example, it renames the attribute `colour` of the sales department to `color`. It also copies the reference `engine`. In the view, this reference points to the `EngineInfo` objects created by the second query.

*Listing 2: View definition of the car example ([`car/dealerview.nj`](car/dealerview.nj)).*

```
export dealerview to "http://vitruv.tools/models/dealerview"

import "http://vitruv.tools/models/cardealer" as sales
import "http://vitruv.tools/models/carengineering" as engineering
import "http://vitruv.tools/models/carservice" as service

from sales.Car c
join engineering.Car e
    on c.productNumber == e.serialNumber
create DealerCar {
    c.productNumber
    c.model
    c.price
    color = c.colour
    consumption = e.fuelConsumption
    priceWithTax := c.price * 1.19
    e.engine
}

from engineering.Engine
create EngineInfo

from sales.Car c
join engineering.Car e
    on c.productNumber == e.serialNumber
left join service.ServiceRecord s
    with e using serialNumber
group by c
create ServiceSummary {
    productNumber := c.same[ it.productNumber ]
    numServices := s.filterNull.size
    totalCost := s.filterNull.sum[ it.cost ]
}
```

**Second query (`EngineInfo`):** has no body. It therefore copies the class `Engine` with all the attributes it has.

**Third query (`ServiceSummary`):** joins the three models. The `left join` keeps cars without service records. For them, `s` is `null`. `group by c` combines all service records of a car into one `ServiceSummary`, so the aliases `c`, `e` and `s` now refer to lists. For a car without service records, `s` is a list that contains this `null`. `filterNull` removes it, so that the number of services is 0 and not 1. The product number is the same for all elements of a group and is taken with `same`. The number of services and their total cost are calculated from the list of service records.

### 7.3 Visualize the Query

Since the meta-models of the car example are in the opened tutorial folder, the extension finds them as well. As in the restaurant example, the command **Show Query Visualization** shows the resulting view type (Figure 6). It consists of three classes:

- `DealerCar` with the attributes `productNumber`, `model`, `price`, `color`, `consumption` and `priceWithTax`
- `EngineInfo` with `code`, `power` and `fuelType`, connected to `DealerCar` by the reference `engine`
- `ServiceSummary` with `productNumber`, `numServices` and `totalCost`

The attribute `fuelType` of `Engine` has the enum type `FuelType`, so NeoJoin copies the enum into the view type as well (`dealerview.FuelType`).

![Visualization of the dealer view type in VS Code](images/car-visualization.png)

*Figure 6: Visualization of the dealer view type in VS Code.*

### 7.4 Generate View

We generate the view type and the view with the CLI as in [Section 6.4](#64-generate-the-view-type-and-the-view). In the folder `car` of the tutorial, run:

```sh
java -jar <pathToCLI>/tools.vitruv.neojoin.frontend.cli.jar -m models -g dealerview.nj.ecore dealerview.nj
java -jar <pathToCLI>/tools.vitruv.neojoin.frontend.cli.jar -m models -i instances -t dealerview.xmi dealerview.nj
```

Given the example models in Table 3 and the query from Listing 2 we obtain the view in Table 4. The car C-004 does not appear in the view, since it does not exist in engineering, while C-002 appears in `ServiceSummary` with zero services due to the left join.

*Table 3: Source models of the car example ([`car/instances`](car/instances)).*

Sales, `Car`:

| productNumber | model    | price (€) | colour |
| ------------- | -------- | --------: | ------ |
| C-001         | Avanto   | 32000     | red    |
| C-002         | Avanto   | 34500     | blue   |
| C-003         | Volta    | 45900     | black  |
| C-004         | Compacto | 21900     | white  |

Engineering, `Car`:

| serialNumber | fuelConsumption | engine |
| ------------ | --------------: | ------ |
| C-001        | 6.2             | P110   |
| C-002        | 6.5             | P110   |
| C-003        | 17.8            | E150   |

Engineering, `Engine`:

| code | power (kW) | fuelType |
| ---- | ---------: | -------- |
| P110 | 110        | PETROL   |
| E150 | 150        | ELECTRIC |

Service, `ServiceRecord`:

| serialNumber | mileage (km) | cost (€) |
| ------------ | -----------: | -------: |
| C-001        | 15000        | 240.00   |
| C-001        | 30000        | 410.00   |
| C-003        | 20000        | 180.00   |

*Table 4: Resulting view for the car example.*

`DealerCar`:

| productNumber | model  | price (€) | color | consumption | priceWithTax (€) | engine |
| ------------- | ------ | --------: | ----- | ----------: | ---------------: | ------ |
| C-001         | Avanto | 32000     | red   | 6.2         | 38080            | P110   |
| C-002         | Avanto | 34500     | blue  | 6.5         | 41055            | P110   |
| C-003         | Volta  | 45900     | black | 17.8        | 54621            | E150   |

`EngineInfo`:

| code | power (kW) | fuelType |
| ---- | ---------: | -------- |
| P110 | 110        | PETROL   |
| E150 | 150        | ELECTRIC |

`ServiceSummary`:

| productNumber | numServices | totalCost (€) |
| ------------- | ----------: | ------------: |
| C-001         | 2           | 650.00        |
| C-002         | 0           | 0.00          |
| C-003         | 1           | 180.00        |

## References

1. NeoJoin. GitHub repository, <https://github.com/vitruv-tools/NeoJoin>, accessed 26.11.2026.
2. L. König, T. Stickling, D. Ritz and E. Burger. Towards dynamic views on heterogeneous models – the NeoJoin view definition language. In *Joint Proceedings of the STAF 2025 Workshops*, Koblenz, Germany, 2025. DOI: [10.5445/IR/1000182351](https://doi.org/10.5445/IR/1000182351).
3. L. König, T. Stickling, A. Kocher, H. K. Çakmak, E. Burger, V. Hagenmeyer, A. Koziolek and R. Reussner. Language design of the NeoJoin view definition language. *Journal of Object Technology*, 25(3), 2026. DOI: [10.5381/jot.2026.25.3.a1](https://doi.org/10.5381/jot.2026.25.3.a1).
4. L. König, D. Ritz and E. Burger. Transforming relational model queries to triple graph grammars. In *2nd International Workshop on Model Management (MoM), co-located with MODELS 2025*, Grand Rapids, MI, USA, pages 752–761. IEEE, 2025. DOI (preprint): [10.5445/IR/1000185585](https://doi.org/10.5445/IR/1000185585).
