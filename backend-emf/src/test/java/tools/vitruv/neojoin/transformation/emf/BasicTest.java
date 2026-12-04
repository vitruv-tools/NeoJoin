package tools.vitruv.neojoin.transformation.emf;

import org.eclipse.xtext.xbase.XExpression;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static tools.vitruv.neojoin.transformation.emf.InstanceModelAssertions.assertThat;

public class BasicTest extends DefaultTransformationTest {

    @Test
    void basic() throws TransformatorException {
        var result = transform("""
            from Restaurant r create { r.name }
            """);

        assertThat(result)
            .hasInstance("Restaurant", named("Pizzeria Toni"))
            .hasInstance("Restaurant", named("Brauhaus"))
            .hasNoMoreInstances();
    }

    @Test
    void implicitFeatureAccess() throws TransformatorException {
        var result = transform("""
            from Restaurant create { name }
            """);

        assertThat(result)
            .hasInstance("Restaurant", named("Pizzeria Toni"))
            .hasInstance("Restaurant", named("Brauhaus"))
            .hasNoMoreInstances();
    }

    @Test
    void condition() throws TransformatorException {
        var result = transform("""
            from Restaurant r where r.name.startsWith("Pizzeria") create { r.name }
            """);

        assertThat(result)
            .hasInstance("Restaurant", named("Pizzeria Toni"))
            .hasNoMoreInstances();
    }

    @Test
    void multipleConditions() throws TransformatorException {
        var result = transform("""
            from Restaurant r
            where r.name.startsWith("Pizzeria")
            where r.name.endsWith("Toni")
            create { r.name }
            """);

        assertThat(result)
            .hasInstance("Restaurant", named("Pizzeria Toni"))
            .hasNoMoreInstances();
    }

    @Test
    void multipleConditionsAreConjunctive() throws TransformatorException {
        var result = transform("""
            from Restaurant r
            where r.name.startsWith("Pizzeria")
            where r.name.startsWith("Brau")
            create { r.name }
            """);

        assertThat(result)
            .hasNoMoreInstances();
    }

    @Test
    void multipleConditionsWithNullCheck() throws TransformatorException {
        var result = transform("""
            from Restaurant r
            where r.address !== null
            where r.address.length > 100
            create { r.name }
            """);

        assertThat(result)
            .hasNoMoreInstances();
    }

    @Test
    void expression() throws TransformatorException {
        var result = transform("""
            from Restaurant r create {
                r.name
                len := r.name.length
            }
            """);

        assertThat(result)
            .hasInstance(
                "Restaurant", named("Pizzeria Toni"), rest ->
                    assertThat(rest)
                        .hasAttribute("name", "Pizzeria Toni")
                        .hasAttribute("len", 13)
            )
            .hasInstance(
                "Restaurant", named("Brauhaus"), rest ->
                    assertThat(rest)
                        .hasAttribute("name", "Brauhaus")
                        .hasAttribute("len", 8)
            )
            .hasNoMoreInstances();
    }

    @Test
    void multiClass() throws TransformatorException {
        var result = transform("""
            from Restaurant r create {
                r.name
            }

            from Food f create {
                f.name
            }
            """);

        assertThat(result)
            .hasInstance("Restaurant", named("Pizzeria Toni"))
            .hasInstance("Restaurant", named("Brauhaus"))
            .hasInstance("Food", named("Pizza Margherita"))
            .hasInstance("Food", named("Maultaschen"))
            .hasInstance("Food", named("Fanta"))
            .hasNoMoreInstances();
    }

    @Test
    void multiClassWithReference() throws TransformatorException {
        var result = transform("""
            from Restaurant r create {
                r.name
                r.sells
            }

            from Food f create {
                f.name
            }
            """);

        assertThat(result)
            .hasInstance(
                "Restaurant", named("Pizzeria Toni"), rest ->
                    assertThat(rest)
                        .hasManyReference(
                            "sells", named("Pizza Margherita"), named("Fanta")
                        )
            )
            .hasInstance(
                "Restaurant", named("Brauhaus"), rest ->
                    assertThat(rest).hasManyReference("sells", named("Maultaschen"), named("Fanta"))
            )
            .hasInstance("Food", named("Pizza Margherita"))
            .hasInstance("Food", named("Maultaschen"))
            .hasInstance("Food", named("Fanta"))
            .hasNoMoreInstances();
    }

    @Test
    void renamedTarget() throws TransformatorException {
        var result = transform("""
            from Restaurant r create {
                r.name
                r.sells
            }

            from Food f create TastyFood {
                f.name
            }
            """);

        assertThat(result)
            .hasInstance("Restaurant", named("Pizzeria Toni"))
            .hasInstance("Restaurant", named("Brauhaus"))
            .hasInstance("TastyFood", named("Pizza Margherita"))
            .hasInstance("TastyFood", named("Maultaschen"))
            .hasInstance("TastyFood", named("Fanta"))
            .hasNoMoreInstances();
    }

    @Test
    void failingExpressionReportsTheExpressionAsSource() {
        assertThatThrownBy(() ->
            transform("""
                from Restaurant r create {
                    ratio := r.numEmployees / 0
                }
                """)
        ).isInstanceOf(TransformatorException.class)
            .hasMessageStartingWith(
                "Failed to transform models: error during expression evaluation: [ArithmeticException]"
            )
            .extracting(e -> ((TransformatorException) e).getSourceElement())
            .isInstanceOf(XExpression.class);
    }

    @Test
    void failingConditionReportsTheConditionAsSource() {
        assertThatThrownBy(() ->
            transform("""
                from Restaurant r where r.numEmployees / 0 > 1 create { r.name }
                """)
        ).isInstanceOf(TransformatorException.class)
            .extracting(e -> ((TransformatorException) e).getSourceElement())
            .isInstanceOf(XExpression.class);
    }

    @Test
    void conditionThatEvaluatesToNullIsReported() {
        assertThatThrownBy(() ->
            transform("""
                from Restaurant r where (null as Boolean) create { r.name }
                """)
        ).isInstanceOf(TransformatorException.class)
            .hasMessage(
                "Failed to transform models: error during condition evaluation: unexpected result type: "
                    + "expected = boolean, actual = null"
            )
            .extracting(e -> ((TransformatorException) e).getSourceElement())
            .isInstanceOf(XExpression.class);
    }

    @Test
    void missingTarget() {
        assertThatThrownBy(() ->
            transform("""
                from Restaurant create

                from Food f
                where false
                create TastyFood {}
                """)
        ).hasMessage(
            "Failed to transform models: no target instance of class 'TastyFood' found for source instance of class "
                + "'Food'"
        );
    }

    @Test
    void ambiguousTarget() {
        assertThatThrownBy(() ->
            transform("""
                from Restaurant create

                from Food f
                join Food f2
                create TastyFood {}
                """)
        ).hasMessage(
            "Failed to transform models: multiple target instances of class 'TastyFood' found for source instance "
                + "of class 'Food'"
        );
    }

    @Test
    void indirectFeatureCopy() throws TransformatorException {
        transform("""
            from restaurant.Store s create Store {
                s.restaurants.first.sells
            }
            """);
    }

    @Test
    void notManyReference() throws TransformatorException {
        transform("""
            from Restaurant r create {
                r.name
                sells := r.sells.first
            }
            """);
    }

    @Test
    void selfReference() throws TransformatorException {
        var result = transform("""
            from Restaurant rest
            create Result {
                rest.name
                self := rest
            }
            """);

        assertThat(result)
            .hasInstance(
                "Result", named("Pizzeria Toni"), rest ->
                    assertThat(rest)
                        .hasAttribute("name", "Pizzeria Toni")
                        .hasReference("self", other -> other == rest)
            )
            .hasInstance(
                "Result", named("Brauhaus"), rest ->
                    assertThat(rest)
                        .hasAttribute("name", "Brauhaus")
                        .hasReference("self", other -> other == rest)
            )
            .hasNoMoreInstances();
    }

    @Test
    void nullValueInFeature() throws TransformatorException {
        var result = transform("""
            from Restaurant rest
            create Result {
                rest.name
                test := rest.sells.findFirst[false]
            }
            """);

        assertThat(result)
            .hasInstance(
                "Result", named("Pizzeria Toni"), rest ->
                    assertThat(rest)
                        .hasReference("test", other -> other == null)
            )
            .hasInstance(
                "Result", named("Brauhaus"), rest ->
                    assertThat(rest)
                        .hasReference("test", other -> other == null)
            );
    }

    @Test
    void noSourceTest() throws TransformatorException {
        var result = transform("""
            create Result {
                test := 5 + 7
            }
            """);

        assertThat(result)
            .hasInstance(
                "Result", any(), res ->
                    assertThat(res)
                        .hasAttribute("test", 12)
            )
            .hasNoMoreInstances();
    }

    @Test
    void manyAttribute() throws TransformatorException {
        var result = transform("""
            create Test {
                test [*] := #[1, 2]
            }
            """);

        assertThat(result)
            .hasInstance(
                "Test", any(), test ->
                    assertThat(test)
                        .hasAttribute("test", List.of(1, 2))
            )
            .hasNoMoreInstances();
    }

    @Test
    void containmentError() {
        assertThatThrownBy(() ->
            transform("""
                from Restaurant r create {
                    sells [containment] := r.sells
                }
                """)
        ).hasMessage(
            "Failed to transform models: cannot add target instance of class 'Food' to containment reference "
                + "'Restaurant.sells' because it is already contained in another instance of class 'Restaurant'"
        );
    }

    @Test
    void subQuery() throws TransformatorException {
        var result = transform("""
            from Restaurant r
            where r.name.startsWith("Pizzeria")
            create {
                r.name
                r.sells create {
                    it.name
                    it.price
                }
            }
            """);

        assertThat(result)
            .hasInstance(
                "Restaurant", named("Pizzeria Toni"), rest ->
                    assertThat(rest)
                        .hasAttribute("name", "Pizzeria Toni")
                        .hasManyReference("sells", named("Pizza Margherita"), named("Fanta"))
            )
            .hasInstance("Food", named("Pizza Margherita"))
            .hasInstance("Food", named("Fanta"))
            .hasInstance("Food", named("Maultaschen"))
            .hasNoMoreInstances();
    }

    @Test
    void typeCast() throws TransformatorException {
        var result = internalTransform("""
            export package to "http://example.com"
            import "http://vitruv.tools/typecasts"

            from Test create {
                it.name

                p1: EByte = it.attrShort
                p2: EInt = it.attrShort
                p3: ELong = it.attrShort
                p4: EFloat = it.attrShort
                p5: EDouble = it.attrShort
            }
            """);

        assertThat(result)
            .hasInstance(
                "Test", named("basic"), t ->
                    assertThat(t)
                        .hasAttribute("p1", (byte) 30000)
                        .hasAttribute("p2", (int) 30000)
                        .hasAttribute("p3", (long) 30000)
                        .hasAttribute("p4", (float) 30000)
                        .hasAttribute("p5", (double) 30000)
            );
    }

    @Test
    void typeCastFromBoxed() throws TransformatorException {
        var result = internalTransform("""
            export package to "http://example.com"
            import "http://vitruv.tools/typecasts"

            from Test create {
                it.name

                p1: EByte = it.attrShortObj
                p2: EInt = it.attrShortObj
                p3: ELong = it.attrShortObj
                p4: EFloat = it.attrShortObj
                p5: EDouble = it.attrShortObj
            }
            """);

        assertThat(result)
            .hasInstance(
                "Test", named("basic"), t ->
                    assertThat(t)
                        .hasAttribute("p1", (byte) 30000)
                        .hasAttribute("p2", (int) 30000)
                        .hasAttribute("p3", (long) 30000)
                        .hasAttribute("p4", (float) 30000)
                        .hasAttribute("p5", (double) 30000)
            );
    }

}
