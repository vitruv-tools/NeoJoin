# Conformance Validation

Checks whether a view type conforms to a reference meta-model. A view type conforms to a reference if every valid instance of the view type is also a valid instance of the reference, so that anything written against the reference keeps working when it is handed a view.

The check is implemented by the module `conformancevalidator`, see its [readme](../conformancevalidator/readme.md). How NeoJoin uses it through the `conforms to` clause is described in the [project readme](../readme.md#conformance-validation).

## How the Check Works

The check runs in two phases.

**Phase I** compares the two meta-models with EMF Compare and returns a list of `Diff`s. The view type is always the left side and the reference the right side. An `ADD` therefore means that an element exists in the view type but not in the reference, and a `DELETE` means the reverse. The default comparison and matching engines of EMF Compare are used, without additional filters.

**Phase II** evaluates every difference against every rule that the selected strictness allows. A rule is written against one specific kind of difference and either applies to a given difference or does not, so it never reports more than one violation per difference.

## Strictness

NeoJoin selects the strictness per view type through the optional `strict` keyword of the `conforms to` clause, see the [project readme](../readme.md#conformance-validation).

Every rule carries one of three categories, and the strictness decides which of them are evaluated:

| Category                  | Meaning                                                                          | `SUBTYPE` | `EXACT_MATCH` |
| ------------------------- | -------------------------------------------------------------------------------- | --------- | ------------- |
| `NON_BREAKING`            | The difference leaves the conformance relation intact                            | ignored   | reported      |
| `BREAKING_RESOLVABLE`     | The relation is broken, and the query can be rewritten to repair it              | reported  | reported      |
| `BREAKING_NOT_RESOLVABLE` | The relation is broken, and only a change to the reference meta-model repairs it | reported  | reported      |

Rules of a category the chosen strictness does not allow are never evaluated.

## Rules

Rule 0 and Rule 1 have no rule class. They state that a difference is conforming under every strictness and are listed here because they appear in the difference list.

The rules use two terms. The reference *requires* a classifier if a mandatory feature (`lowerBound >= 1`) of a class of the reference, including inherited features, has it as its type. A type of the view type is *compatible* with a type of the reference if both have the same name, or if it is a class that has the reference class (by name) among its supertypes.

| Rule    | Difference                | Condition                                                                                    | Category                  |
| ------- | ------------------------- | -------------------------------------------------------------------------------------------- | ------------------------- |
| Rule 0  | `MOVE`                    | elements of a multi-valued feature appear in a different order                               | ignored                   |
| Rule 1  | `CHANGE` on package data  | `name`, `nsURI` or `nsPrefix` of the package differ                                          | ignored                   |
| Rule 2  | `ADD` of feature          | the view type declares a feature the reference does not                                      | `NON_BREAKING`            |
| Rule 3  | `DELETE` of feature       | the feature is mandatory in the reference                                                    | `BREAKING_RESOLVABLE`     |
| Rule 4  | `DELETE` of feature       | the feature is optional in the reference                                                     | `NON_BREAKING`            |
| Rule 5  | `CHANGE` on `lowerBound`  | the reference requires more values than the view type                                        | `BREAKING_RESOLVABLE`     |
| Rule 6  | `CHANGE` on `lowerBound`  | the view type requires at least as many values as the reference                              | `NON_BREAKING`            |
| Rule 7  | `CHANGE` on `upperBound`  | the view type allows more values than the reference                                          | `BREAKING_RESOLVABLE`     |
| Rule 8  | `CHANGE` on `upperBound`  | the view type allows the same number of values or fewer                                      | `NON_BREAKING`            |
| Rule 9  | `CHANGE` on `eType`       | the type of the view type is not compatible with the reference type                          | `BREAKING_RESOLVABLE`     |
| Rule 10 | `CHANGE` on `eType`       | the type of the view type is compatible with the reference type                              | `NON_BREAKING`            |
| Rule 11 | `DELETE` of class         | the reference requires the class                                                             | `BREAKING_RESOLVABLE`     |
| Rule 12 | `DELETE` of class         | the reference does not require the class                                                     | `NON_BREAKING`            |
| Rule 13 | `DELETE` of supertype     | the supertype declares or inherits a mandatory feature, even if the class declares it itself | `BREAKING_NOT_RESOLVABLE` |
| Rule 14 | `ADD` of supertype        | the view type class extends a supertype the reference does not                               | `NON_BREAKING`            |
| Rule 15 | `DELETE` of supertype     | the supertype neither declares nor inherits a mandatory feature                              | `NON_BREAKING`            |
| Rule 16 | `DELETE` of enum          | the reference requires the enumeration                                                       | `BREAKING_RESOLVABLE`     |
| Rule 17 | `DELETE` of enum          | the reference does not require the enumeration                                               | `NON_BREAKING`            |
| Rule 18 | `ADD` of enum literal     | the view type declares a literal the reference does not                                      | `BREAKING_NOT_RESOLVABLE` |
| Rule 19 | `DELETE` of enum literal  | the reference declares a literal the view type does not                                      | `NON_BREAKING`            |
| Rule 20 | `CHANGE` on `unique`      | the reference requires unique values, the view type does not                                 | `BREAKING_RESOLVABLE`     |
| Rule 21 | `CHANGE` on `unique`      | the view type requires unique values, the reference does not                                 | `NON_BREAKING`            |
| Rule 22 | `CHANGE` on `containment` | the containment differs, in either direction                                                 | `BREAKING_RESOLVABLE`     |
| Rule 23 | `CHANGE` on `abstract`    | the reference declares the class abstract, the view type does not                            | `BREAKING_NOT_RESOLVABLE` |
| Rule 24 | `CHANGE` on `abstract`    | the view type declares the class abstract, the reference does not                            | `NON_BREAKING`            |
| Rule 25 | `CHANGE` on `eOpposite`   | the reference declares an opposite the view type does not                                    | `BREAKING_NOT_RESOLVABLE` |
| Rule 26 | `ADD` of package          | the view type declares a subpackage the reference does not                                   | `NON_BREAKING`            |
| Rule 27 | `ADD` of class            | the view type declares a class the reference does not                                        | `NON_BREAKING`            |
| Rule 28 | `ADD` of enum             | the view type declares an enumeration the reference does not                                 | `NON_BREAKING`            |
| Rule 29 | `DELETE` of package       | the subpackage contains a classifier the reference requires                                  | `BREAKING_NOT_RESOLVABLE` |
| Rule 30 | `DELETE` of package       | nothing outside the subpackage requires its classifiers                                      | `NON_BREAKING`            |

Rule 18, Rule 25 and Rule 29 are not resolvable by a query: the generator copies the data types (including enumerations) that the view type uses from the source meta-models and a query cannot change their literals, the generator does not set opposite references, and it does not create subpackages. Rule 13 (supertypes) and Rule 23 (abstract classes) also have the category `BREAKING_NOT_RESOLVABLE`, although a query can declare supertypes with `extends` and abstract classes with `abstract`, see [#422](https://github.com/vitruv-tools/NeoJoin/issues/422).

Rule 13 does not check whether the view type class declares the mandatory features of the deleted supertype itself (flattened inheritance), so it can report a violation that the view type would not actually have.

Rule 26 cannot fire for a view type that NeoJoin generates, although it works on any pair of packages: a generated package has no subpackages. Rules 10, 14 and 24 can fire for a generated view type, because a generated class can have supertypes (`extends`) and can be abstract (`abstract`).

Rules that react to an addition or a deletion only apply when the containing element exists on both sides. A classifier that is added or deleted as a whole is therefore reported once by its own rule, and not once more for each of its features or literals, which EMF Compare reports as separate differences.
