package tools.vitruv.neojoin.transformation.emf;

import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EClassifier;
import org.eclipse.emf.ecore.EEnum;
import org.eclipse.emf.ecore.EEnumLiteral;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.EStructuralFeature;
import org.eclipse.emf.ecore.resource.Resource;
import org.jspecify.annotations.Nullable;
import tools.vitruv.neojoin.common.ThrowingFunction;
import tools.vitruv.neojoin.common.TypeCasts;
import tools.vitruv.neojoin.model.AQR;
import tools.vitruv.neojoin.model.AQRFeature;
import tools.vitruv.neojoin.model.AQRTargetClass;
import tools.vitruv.neojoin.model.ExpressionInterpreter;
import tools.vitruv.neojoin.transformation.emf.source.GroupingSource;
import tools.vitruv.neojoin.transformation.emf.source.InstanceSourceFactory;
import tools.vitruv.neojoin.common.TypeCasts;
import tools.vitruv.neojoin.common.Result;
import tools.vitruv.neojoin.common.ThrowingRunnable;
import tools.vitruv.neojoin.model.ExpressionInterpreter;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;

import static java.util.stream.Collectors.toList;
import static tools.vitruv.neojoin.common.Assertions.check;
import static tools.vitruv.neojoin.common.Assertions.fail;
import static tools.vitruv.neojoin.common.Utils.collectFailingFast;

/**
 * Transforms the given source instance models based on the given {@link AQR query}.
 *
 * @see #transform()
 */
public class Transformator {

    private final ExpressionInterpreter expressionInterpreter;
    private final AQR aqr;
    private final EPackage targetMetaModel;
    private final InstanceSourceFactory instanceSourceFactory;
    private final Map<String, Object> parameters;

    private @Nullable EObject root;
    private final TargetMap targetMap;
    private final List<ThrowingRunnable<TransformatorException>> delayedActions = new ArrayList<>();

    /**
     * Creates a new transformator for transforming the given source instance models into an instance of the given
     * target meta-model based on the given query.
     *
     * @param expressionInterpreter for evaluating feature expressions and conditions
     * @param aqr                   query representation
     * @param targetMetaModel       target meta-model that corresponds to the given query representation
     * @param sourceInstanceModels  map from {@link EPackage package} to the corresponding instance model
     *                              {@link Resource resource}
     * @param parameters            map from parameter name to parameter value
     */
    public Transformator(
        ExpressionInterpreter expressionInterpreter,
        AQR aqr,
        EPackage targetMetaModel,
        Map<EPackage, Resource> sourceInstanceModels,
        Map<String, Object> parameters
    ) {
        this.expressionInterpreter = expressionInterpreter;
        this.aqr = aqr;
        this.targetMetaModel = targetMetaModel;
        this.instanceSourceFactory = new InstanceSourceFactory(sourceInstanceModels);
        this.parameters = parameters;
        this.targetMap = new TargetMap(aqr.imports());
    }

    /**
     * Register an action to be executed after the instance creation phase.
     */
    private void later(ThrowingRunnable<TransformatorException> action) {
        delayedActions.add(action);
    }

    /**
     * Transforms the given source instance models.
     *
     * @throws TransformatorException if a user caused error arises during transformation
     *                                (e.g. exception while evaluating an expression)
     * @implNote Transformation is performed in 2 phases: First all instances in the target model are created but its
     *     features not yet populated because an instance could reference another instance that has not been created
     *     yet. In the second phase, the features for all instances are populated.
     */
    public EObject transform() throws TransformatorException {
        check(root == null, "model already transformed");

        // phase 1:
        // create root instance
        var roots = transformTargetClass(aqr.root());
        check(
            roots.size() == 1, () -> "expected exactly one root instance of type %s, but found %d".formatted(
                aqr.root().name(),
                roots.size()
            )
        );
        root = roots.getFirst();

        // create other instances and store them in the root instance
        for (var feature : aqr.root().features()) {
            if (feature instanceof AQRFeature.Reference rootRef && rootRef.kind() instanceof AQRFeature.Kind.Generate) {
                var instances = transformTargetClass(rootRef.type());
                root.eSet(root.eClass().getEStructuralFeature(rootRef.name()), instances);
            }
        }

        // phase 2: populate instances
        for (var action : delayedActions) {
            action.run();
        }
        delayedActions.clear();

        return root;
    }

    private EClass getTargetClass(String name) {
        var clazz = targetMetaModel.getEClassifier(name);
        check(clazz != null, () -> "no class named '%s' found in target meta-model".formatted(name));
        return (EClass) clazz;
    }

    private List<EObject> transformTargetClass(AQRTargetClass targetClass) throws TransformatorException {
        var clazz = getTargetClass(targetClass.name());

        var source = targetClass.source();
        if (source == null) { // no source -> create a single instance
            return List.of(createTransformedInstance(targetClass, clazz));
        } else {
            var evaluator = new ExpressionEvaluator(expressionInterpreter, source, parameters);
            var instanceSource = instanceSourceFactory.create(source, evaluator);

            if (source.groupingExpressions().isEmpty()) { // no grouping
                return applyTransformationToSourceAndCollectAsList(
                    instanceSource.get(),
                    tuple -> createTransformedInstance(targetClass, clazz, tuple.valueUnsafe(), evaluator)
                );
            } else { // with grouping
                var groupingSource = new GroupingSource(
                    source.groupingExpressions(),
                    instanceSource,
                    evaluator
                );

                return applyTransformationToSourceAndCollectAsList(
                    Objects.requireNonNull(groupingSource.get().valueUnsafe()),
                    tupleOfLists -> createTransformedInstance(targetClass, clazz, tupleOfLists, evaluator)
                );
            }
        }
    }

    /**
     * Create a transformed instance of the given target class.
     *
     * @param targetClass AQR target class
     * @param clazz       EClass of the target class
     * @param mainSource  main source instance to retrieve values from or {@code null} if no main source is available
     * @param allSources  all source instances to register with the created target instance
     * @param context     expression evaluation context
     * @return transformed instance
     */
    private EObject createTransformedInstance(
        AQRTargetClass targetClass,
        EClass clazz,
        @Nullable EObject mainSource,
        Stream<@Nullable EObject> allSources,
        ExpressionEvaluator.Context context
    ) throws TransformatorException {
        check(clazz.getEPackage() == targetMetaModel);
        var targetInstance = targetMetaModel.getEFactoryInstance().create(clazz);
        registerTargetInstance(targetInstance, targetClass, allSources);
        later(() -> populateTargetInstance(targetClass, targetInstance, mainSource, context));
        return targetInstance;
    }

    /**
     * Create a transformed instance of the given target class without source.
     *
     * @param targetClass AQR target class
     * @param clazz       EClass of the target class
     * @return transformed instance
     */
    private EObject createTransformedInstance(AQRTargetClass targetClass, EClass clazz) throws TransformatorException {
        check(targetClass.source() == null);
        var context = ExpressionEvaluator.createContext(expressionInterpreter);
        return createTransformedInstance(targetClass, clazz, null, Stream.of(), context);
    }

    /**
     * Create a transformed instance of the given target class.
     *
     * @param targetClass   AQR target class
     * @param clazz         EClass of the target class
     * @param instanceTuple instance tuple
     * @param evaluator     expression evaluator
     * @return transformed instance
     */
    private EObject createTransformedInstance(
        AQRTargetClass targetClass,
        EClass clazz,
        InstanceTuple instanceTuple,
        ExpressionEvaluator evaluator
    ) throws TransformatorException {
        var mainSource = instanceTuple.stream().findFirst().orElseThrow();
        var context = evaluator.createContext(instanceTuple, null);
        return createTransformedInstance(targetClass, clazz, mainSource, instanceTuple.stream(), context);
    }

    /**
     * Transform target class with the given grouping instance source.
     *
     * @param targetClass  AQR target class
     * @param clazz        EClass of the target class
     * @param tupleOfLists tuple of instance lists
     * @param evaluator    expression evaluator
     * @return list of transformed instances
     * @throws TransformatorException
     */
    private EObject createTransformedInstance(
        AQRTargetClass targetClass,
        EClass clazz,
        List<List<EObject>> tupleOfLists,
        ExpressionEvaluator evaluator
    ) throws TransformatorException {
        var context = evaluator.createContext(tupleOfLists.iterator(), null);
        return createTransformedInstance(
            targetClass,
            clazz,
            null,
            tupleOfLists.stream().flatMap(List::stream),
            context
        );
    }

    private void registerTargetInstance(
        EObject targetInstance,
        AQRTargetClass targetClass,
        Stream<@Nullable EObject> sources
    ) {
        sources.filter(Objects::nonNull).forEach(source -> targetMap.register(source, targetClass, targetInstance));
    }

    private void populateTargetInstance(
        AQRTargetClass targetClass,
        EObject target,
        @Nullable EObject source,
        ExpressionEvaluator.Context context
    ) throws TransformatorException {
        for (var feature : targetClass.features()) {
            if (feature.kind() instanceof AQRFeature.Kind.Generate) {
                continue; // generated features are populated elsewhere
            }

            switch (feature) {
                case AQRFeature.Attribute attr -> populateAttribute(attr, target, source, context);
                case AQRFeature.Reference ref -> populateReference(ref, target, source, context);
                case AQRFeature.EcoreReference ref -> populateEcoreReference(ref, target, source, context);
            }
        }
    }

    private void populateAttribute(
        AQRFeature.Attribute attribute,
        EObject target,
        @Nullable EObject source,
        ExpressionEvaluator.Context context
    ) throws TransformatorException {
        var feature = target.eClass().getEStructuralFeature(attribute.name());
        var value = evaluateFeature(attribute.kind(), source, context);
        if (value instanceof EEnumLiteral enumLiteral) {
            var targetEnum = (EEnum) feature.getEType();
            value = targetEnum.getEEnumLiteral(enumLiteral.getName());
            check(value != null);
        }
        value = cast(value, feature.getEType(), feature.isMany());
        target.eSet(feature, value);
    }

    private @Nullable Object cast(@Nullable Object value, EClassifier to, boolean isMany) {
        if (value == null) {
            return null;
        }

        if (to.getInstanceClass() == null) {
            return value;
        }

        if (isMany) {
            var list = (List<?>) value;
            return list.stream()
                .map(v -> cast(v, to, false))
                .toList();
        } else {
            return TypeCasts.cast(value, to.getInstanceClass());
        }
    }

    private void populateReference(
        AQRFeature.Reference ref,
        EObject target,
        @Nullable EObject source,
        ExpressionEvaluator.Context context
    ) throws TransformatorException {
        var value = evaluateFeature(ref.kind(), source, context);
        var mappedValue = value != null ? mapInstances(value, ref.type()) : null;
        if (mappedValue != null && ref.options().isContainment()) {
            checkNotAlreadyContained(mappedValue, target, ref);
        }
        target.eSet(target.eClass().getEStructuralFeature(ref.name()), mappedValue);
    }

    /**
     * Ecore classes have no target class, so the referenced source instance must be the source of exactly one target
     * instance, to which the reference then points.
     */
    private void populateEcoreReference(
        AQRFeature.EcoreReference ref,
        EObject target,
        @Nullable EObject source,
        ExpressionEvaluator.Context context
    ) throws TransformatorException {
        var value = evaluateFeature(ref.kind(), source, context);
        var mappedValue = value != null ? mapInstances(value) : null;
        if (mappedValue != null && ref.options().isContainment()) {
            checkNotAlreadyContained(mappedValue, target, ref);
        }
        target.eSet(target.eClass().getEStructuralFeature(ref.name()), mappedValue);
    }

    private Object mapInstances(Object instance) throws TransformatorException {
        return mapInstances(instance, targetMap::get);
    }

    private Object mapInstances(Object instance, AQRTargetClass target) throws TransformatorException {
        return mapInstances(instance, (it) -> targetMap.get(it, target));
    }

    private Object mapInstances(Object instance, ThrowingFunction<EObject, EObject, TransformatorException> getTarget) throws TransformatorException {
        return switch (instance) {
            case List<?> list -> applyTransformationToSourceAndCollectAsList(
                list.stream(),
                it -> getTarget.apply((EObject) it)
            );
            default -> getTarget.apply((EObject) instance);
        };
    }

    private void checkNotAlreadyContained(Object value, EObject target, AQRFeature ref) throws TransformatorException {
        if (value instanceof List<?> list) {
            for (var v : list) {
                checkNotAlreadyContained((EObject) v, target, ref);
            }
        } else {
            checkNotAlreadyContained((EObject) value, target, ref);
        }
    }

    private void checkNotAlreadyContained(EObject value, EObject target, AQRFeature ref) throws TransformatorException {
        if (value.eContainer() != null && value.eContainer() != root) {
            throw new TransformatorException(
                ("cannot add target instance of class '%s' to containment reference '%s.%s' "
                    + "because it is already contained in another instance of class '%s'").formatted(
                    value.eClass().getName(),
                    target.eClass().getName(),
                    ref.name(),
                    value.eContainer().eClass().getName()
                ));
        }
    }

    private @Nullable Object evaluateFeature(
        AQRFeature.Kind featureKind,
        @Nullable EObject source,
        ExpressionEvaluator.Context context
    ) throws TransformatorException {
        if (featureKind.expression() != null) {
            return context.evaluateExpression(Objects.requireNonNull(featureKind.expression()));
        }

        return switch (featureKind) {
            case AQRFeature.Kind.Copy.Implicit(EStructuralFeature feature) -> {
                // the source may be an instance of a sub class of the class declaring the feature
                check(source != null && feature.getEContainingClass().isSuperTypeOf(source.eClass()));
                yield source.eGet(feature);
            }
            // the value is derived by the overriding kind, the overridden feature only provides type and modifiers
            case AQRFeature.Kind.Override override -> evaluateFeature(override.overriding(), source, context);
            default -> fail();
        };
    }

    /**
     * Applies a transformation function to a stream of elements to be transformed.
     * @throws TransformatorException if the transformation fails.
     */
    private <T, R> List<R> applyTransformationToSourceAndCollectAsList(Stream<T> input, ThrowingFunction<T, R, TransformatorException> transformation) throws TransformatorException {
        return Objects.requireNonNull(
            input
                .map(it -> Result.executeCatching(TransformatorException.class, () -> transformation.apply(it)))
                .collect(collectFailingFast(toList()))
                .valueUnsafe()
        );
    }
}
