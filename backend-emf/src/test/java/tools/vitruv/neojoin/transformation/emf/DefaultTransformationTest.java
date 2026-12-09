package tools.vitruv.neojoin.transformation.emf;

import org.eclipse.emf.ecore.EObject;
import tools.vitruv.neojoin.transformation.emf.predicates.InstancePredicates;

import java.util.List;
import java.util.Map;

public abstract class DefaultTransformationTest extends AbstractTransformationTest implements InstancePredicates {

    @Override
    protected List<String> getMetaModelPaths() {
        return List.of("/models/restaurant.ecore", "/models/reviewpage.ecore", "/models/type-casts.ecore");
    }

    @Override
    protected List<String> getInstanceModelPaths() {
        return List.of("/instances/restaurants.xmi", "/instances/reviews.xmi", "/instances/type-casts.xmi");
    }

    protected EObject transform(String query) throws TransformatorException {
        return transform(query, Map.of());
    }

    protected EObject transform(String query, Map<String, Object> parameters) throws TransformatorException {
        return internalTransform("""
            export package to "http://example.com"

            import "http://example.org/restaurant"
            import "http://example.org/reviewpage"

            """ + query, parameters);
    }

}
