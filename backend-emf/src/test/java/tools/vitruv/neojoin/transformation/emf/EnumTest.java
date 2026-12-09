package tools.vitruv.neojoin.transformation.emf;

import org.junit.jupiter.api.Test;

import static tools.vitruv.neojoin.transformation.emf.InstanceModelAssertions.assertThat;

public class EnumTest extends DefaultTransformationTest {

    @Test
    void enumLiteral() throws TransformatorException {
        var result = transform("""
            from Food f
            create Food {
                name = f.name
                typeLiteral := f.type.literal
            }
            """);

        assertThat(result)
            .hasInstance(
                "Food", named("Fanta"), foods -> {
                    assertThat(foods)
                        .hasAttribute("typeLiteral", "DRINK");
                }
            )
            .hasInstance(
                "Food", named("Maultaschen"), foods -> {
                    assertThat(foods)
                        .hasAttribute("typeLiteral", "FOOD");
                }
            )
            .hasInstance(
                "Food", named("Pizza Margherita"), foods -> {
                    assertThat(foods)
                        .hasAttribute("typeLiteral", "FOOD");
                }
            )
            .hasNoMoreInstances();
    }

    @Test
    void enumName() throws TransformatorException {
        var result = transform("""
            from Food f
            create Food {
                name = f.name
                typeName := f.type.name
            }
            """);

        assertThat(result)
            .hasInstance(
                "Food", named("Fanta"), foods -> {
                    assertThat(foods)
                        .hasAttribute("typeName", "DRINK");
                }
            )
            .hasInstance(
                "Food", named("Maultaschen"), foods -> {
                    assertThat(foods)
                        .hasAttribute("typeName", "FOOD");
                }
            )
            .hasInstance(
                "Food", named("Pizza Margherita"), foods -> {
                    assertThat(foods)
                        .hasAttribute("typeName", "FOOD");
                }
            )
            .hasNoMoreInstances();
    }

    @Test
    void enumValue() throws TransformatorException {
        var result = transform("""
            from Food f
            create Food {
                name = f.name
                typeValue := f.type.value
            }
            """);

        assertThat(result)
            .hasInstance(
                "Food", named("Fanta"), foods -> {
                    assertThat(foods)
                        .hasAttribute("typeValue", 1);
                }
            )
            .hasInstance(
                "Food", named("Maultaschen"), foods -> {
                    assertThat(foods)
                        .hasAttribute("typeValue", 0);
                }
            )
            .hasInstance(
                "Food", named("Pizza Margherita"), foods -> {
                    assertThat(foods)
                        .hasAttribute("typeValue", 0);
                }
            )
            .hasNoMoreInstances();
    }

}
