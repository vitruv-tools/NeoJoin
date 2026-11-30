# Conformance Validator

Checks whether a view type conforms to a reference meta-model. A view type conforms to a reference if every valid instance of the view type is also a valid instance of the reference, so that anything written against the reference keeps working when it is handed a view.

The module depends on EMF and EMF Compare. It compares two `EPackage`s and does not need a NeoJoin query as input, so it can be used on its own. How NeoJoin uses it through the `conforms to` clause is described in the [project readme](../readme.md#conformance-validation). The check and its rules are described in [Conformance Validation](../docs/conformance-validation.md).

## Structure

| Class                   | Description                                                                      |
| ----------------------- | -------------------------------------------------------------------------------- |
| `ConformanceValidator`  | Entry point, runs both phases and holds the list of all rules                    |
| `Violation`             | One violation: rule identifier, message, category and the underlying `Diff`      |
| `Category`              | The three categories a rule can have                                             |
| `rules/ConformanceRule` | Base class of every rule, with identifier, category and `check(Diff)`            |
| `rules/Strictness`      | The requirement the view type has to satisfy, selects the categories to evaluate |
| `rules/RuleUtils`       | Conditions and message helpers that more than one rule needs                     |

The rule classes are in three subpackages named after the categories: `rules/nonbreaking`, `rules/breakingresolvable` and `rules/breakingnotresolvable`. Where two rules react to the same kind of difference and one of them is non-breaking, the breaking rule has the plain name, for example `FeatureDeletedRule`, and the non-breaking one in `nonbreaking` carries the prefix `Safe`, for example `SafeFeatureDeletedRule`. Non-breaking rules without such a counterpart, for example `FeatureAddedRule`, have no prefix.

## Adding a rule

1. Write a class in the subpackage of its category that extends `ConformanceRule`, passes its identifier and category to `super(...)` and implements `check(Diff)`.
2. Add an instance of it to `ALL_RULES` in `ConformanceValidator`.
