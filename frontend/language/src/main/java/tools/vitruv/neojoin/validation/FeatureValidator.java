package tools.vitruv.neojoin.validation;

import com.google.inject.Inject;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EClassifier;
import org.eclipse.emf.ecore.EDataType;
import org.eclipse.emf.ecore.EEnum;
import org.eclipse.emf.ecore.EStructuralFeature;
import org.eclipse.xtext.validation.Check;
import org.eclipse.xtext.xbase.XExpression;
import org.eclipse.xtext.xbase.XMemberFeatureCall;
import org.eclipse.xtext.xbase.typesystem.IBatchTypeResolver;
import org.eclipse.xtext.xbase.typesystem.references.LightweightTypeReference;
import org.jspecify.annotations.Nullable;
import tools.vitruv.neojoin.Formatting;
import tools.vitruv.neojoin.aqr.AQRFeatureOptionsBuilder;
import tools.vitruv.neojoin.ast.AstPackage;
import tools.vitruv.neojoin.ast.ConcreteBody;
import tools.vitruv.neojoin.ast.ConcreteFeature;
import tools.vitruv.neojoin.ast.ConcreteMainQuery;
import tools.vitruv.neojoin.ast.FeatureOp;
import tools.vitruv.neojoin.ast.MainQuery;
import tools.vitruv.neojoin.ast.Query;
import tools.vitruv.neojoin.ast.SubQuery;
import tools.vitruv.neojoin.ast.ViewTypeDefinition;
import tools.vitruv.neojoin.common.TypeCasts;
import tools.vitruv.neojoin.jvmmodel.ExpressionHelper;
import tools.vitruv.neojoin.jvmmodel.TypeInfo;
import tools.vitruv.neojoin.jvmmodel.TypeResolutionException;
import tools.vitruv.neojoin.utils.AstUtils;
import tools.vitruv.neojoin.utils.FeatureType.AmbiguousReferenceType;
import tools.vitruv.neojoin.utils.FeatureType.ImplicitReferenceType;
import tools.vitruv.neojoin.utils.FeatureType.QueryReferenceType;
import tools.vitruv.neojoin.utils.FeatureTypeResolver;
import tools.vitruv.neojoin.utils.ImplicitClassCache;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static tools.vitruv.neojoin.validation.MessageFormatting.formatClassifier;

public class FeatureValidator extends ComposableValidator {

    @Inject
    private ExpressionHelper expressionHelper;

    @Inject
    private ImplicitClassCache implicitClassCache;

    @Check
    public void checkUniqueFeatureNames(Query query) {
        var body = AstUtils.getBody(query);
        if (body == null) {
            return;
        }

        var features = AstUtils.getFeatures(body);
        if (features.isEmpty()) {
            return;
        }

        var groupedFeatures = features.stream()
            .flatMap(feature -> {
                var name = AstUtils.getFeatureNameOrNull(feature, expressionHelper);
                if (name != null) {
                    return Stream.of(Map.entry(name, feature));
                } else {
                    return Stream.empty();
                }
            })
            .collect(Collectors.groupingBy(
                Map.Entry::getKey,
                Collectors.mapping(Map.Entry::getValue, Collectors.toList())
            ));
        groupedFeatures.entrySet().stream()
            .filter(entry -> entry.getValue().size() > 1)
            .forEach(entry -> {
                for (var feature : entry.getValue()) {
                    error(
                        "Duplicated feature name '%s'".formatted(entry.getKey()),
                        feature,
                        AstPackage.Literals.FEATURE__NAME
                    );
                }
            });
    }

    @Check
    public void checkCopyFeatureExpression(ConcreteFeature feature) {
        if (feature.getOp() == FeatureOp.COPY) {
            try {
                var eFeature = expressionHelper.getFeatureOrNull(feature.getExpression());
                if (eFeature == null) {
                    error(
                        "Copy feature expression does not reference a feature",
                        feature,
                        AstPackage.Literals.CONCRETE_FEATURE__EXPRESSION
                    );
                }
            } catch (TypeResolutionException e) {
                // ignore: will be handled by type checking
            }
        }
    }

    @Inject
    private IBatchTypeResolver typeResolver;

    private LightweightTypeReference getActualType(XExpression expression) {
        return typeResolver.resolveTypes(expression).getActualType(expression);
    }

    @Check
    public void checkFeatureType(ConcreteFeature feature) {
        TypeInfo inferredType;
        try {
            inferredType = expressionHelper.inferEType(feature.getExpression());
        } catch (TypeResolutionException e) {
            return; // ignore: will be handled by type checking
        }
        if (inferredType == null) {
            error(
                "Unsupported type: " + getActualType(feature.getExpression()),
                feature,
                AstPackage.Literals.CONCRETE_FEATURE__EXPRESSION
            );
            return;
        }

        var inferredClassifier = inferredType.classifier();
        if (inferredClassifier == null) { // null expression
            checkNullExpression(feature);
            return;
        }

        if (feature.getSubQuery() != null) {
            checkSubQuery(feature, inferredClassifier);
        }

        if (feature.getSubQuery() != null && inferredClassifier instanceof EDataType dataType) {
            error(
                "Cannot use a subquery with an attribute expression (%s)".formatted(
                    formatClassifier(AstUtils.getViewType(feature), dataType).plain()
                ),
                feature,
                AstPackage.Literals.CONCRETE_FEATURE__SUB_QUERY
            );
        }

        switch (feature.getType()) {
            case Query query -> checkQueryType(feature, query, inferredClassifier);
            case EEnum eEnum -> checkEnumType(feature, eEnum, inferredClassifier);
            case EDataType eDataType -> checkEDataType(feature, eDataType, inferredClassifier);
            case EClass implicitClass -> checkImplicitClassType(feature, implicitClass, inferredClassifier);
            case null, default -> {}
        }
    }

    /**
     * Checks that the inferred class is the source class of the explicit implicit class or a source class whose
     * implicit class is linked to it as implicit sub class. Otherwise the target instance of the value is not an
     * instance of the implicit class, so the transformation would fail: {@code TargetMap#get} of the EMF backend
     * throws "no target instance of class ... found for source instance of class ..." when the reference is set.
     */
    private void checkImplicitClassType(ConcreteFeature feature, EClass explicitType, EClassifier inferredClassifier) {
        var viewType = AstUtils.getViewType(feature);
        if (inferredClassifier instanceof EClass inferredClass
            && implicitClassCache.getFinder(viewType).isSameOrImplicitSubClass(inferredClass, explicitType)) {
            return;
        }

        error(
            "Type mismatch: cannot convert from %s to %s".formatted(
                formatClassifier(viewType, inferredClassifier).plain(),
                formatClassifier(viewType, explicitType).plain()
            ),
            feature,
            AstPackage.Literals.CONCRETE_FEATURE__EXPRESSION
        );
    }

    private void checkEnumType(ConcreteFeature feature, EEnum eEnum, EClassifier inferredClassifier) {
        if (inferredClassifier != feature.getType()) {
            var viewType = AstUtils.getViewType(feature);
            error(
                "Type mismatch: cannot convert from %s to %s".formatted(
                    formatClassifier(viewType, inferredClassifier).plain(),
                    formatClassifier(viewType, eEnum).plain()
                ),
                feature,
                AstPackage.Literals.CONCRETE_FEATURE__EXPRESSION
            );
        }
    }

    /**
     * Checks whether the inferred type can be applied to the feature.
     * NOTE: This does not cover enums since they are handled separately
     *       (see: {@link  FeatureValidator#checkEnumType(ConcreteFeature feature, EEnum eEnum,
     *       EClassifier inferredClassifier)}).
     *
     * @param feature the feature to be checked against.
     * @param eDataType the type of the feature.
     * @param inferredClassifier the inferred type for the feature.
     */
    private void checkEDataType(ConcreteFeature feature, EDataType eDataType, EClassifier inferredClassifier) {
        var viewType = AstUtils.getViewType(feature);
        if (inferredClassifier instanceof EDataType && !(inferredClassifier instanceof EEnum)) {
            if (!TypeCasts.canCast(inferredClassifier.getInstanceClass(), eDataType.getInstanceClass())) {
                error(
                    "Type mismatch: cannot convert from %s (%s) to %s (%s)".formatted(
                        formatClassifier(viewType, inferredClassifier).plain(),
                        inferredClassifier.getInstanceClass().getSimpleName(),
                        formatClassifier(viewType, eDataType).plain(),
                        eDataType.getInstanceClass().getSimpleName()
                    ),
                    feature,
                    AstPackage.Literals.CONCRETE_FEATURE__EXPRESSION
                );
            }
        } else {
            error(
                "Type mismatch: cannot convert from %s to %s".formatted(
                    formatClassifier(viewType, inferredClassifier).plain(),
                    formatClassifier(viewType, eDataType).plain()
                ),
                feature,
                AstPackage.Literals.CONCRETE_FEATURE__EXPRESSION
            );
        }
    }

    private void checkNullExpression(ConcreteFeature feature) {
        if (feature.getType() == null) { // no explicit type
            error("Cannot infer type", feature, AstPackage.Literals.CONCRETE_FEATURE__EXPRESSION);
        }
        if (feature.getSubQuery() != null) {
            error(
                "Cannot use null expression for a subquery",
                feature,
                AstPackage.Literals.CONCRETE_FEATURE__EXPRESSION
            );
        }
    }

    private void checkSubQuery(ConcreteFeature feature, @Nullable EClassifier inferredClassifier) {
        if (inferredClassifier instanceof EDataType dataType) {
            error(
                "Cannot use a subquery with an attribute expression (%s)".formatted(
                    formatClassifier(AstUtils.getViewType(feature), dataType).plain()
                ),
                feature,
                AstPackage.Literals.CONCRETE_FEATURE__SUB_QUERY
            );
        }
        if (feature.getType() != null && feature.getType() != feature.getSubQuery()) {
            error(
                "Type mismatch: explicit type does not match subquery type",
                feature,
                AstPackage.Literals.FEATURE__TYPE
            );
        }
    }

    private void checkQueryType(ConcreteFeature feature, Query explicitType, EClassifier inferredClassifier) {
        if (inferredClassifier instanceof EClass inferredClass) {
            var viewType = AstUtils.getViewType(feature);
            var assignable = findQueriesSelectingAssignableToType(viewType, explicitType, inferredClass);
            if (assignable.size() > 1) {
                // the target class of the inferred type must be unambiguously assignable to the explicit type,
                // otherwise the transformation could not decide which target instance to reference
                error(
                    "Ambiguous target class for source class %s. Possible candidates: %s".formatted(
                        formatClassifier(viewType, inferredClass).quoted(),
                        assignable.stream().map(q -> AstUtils.getTargetName(q, expressionHelper)).sorted()
                            .collect(Collectors.joining(", "))
                    ),
                    feature,
                    AstPackage.Literals.CONCRETE_FEATURE__EXPRESSION
                );
                return;
            } else if (assignable.size() == 1
                || isSelectedByQueryAssignableToType(viewType, explicitType, inferredClass)) {
                return;
            }
        }

        if (explicitType instanceof SubQuery subQuery
            && AstUtils.inferSubQuerySourceType(subQuery, expressionHelper) == null) {
            return; // will be handled elsewhere
        }

        error(
            "Type mismatch: cannot convert from %s to %s".formatted(
                formatClassifier(AstUtils.getViewType(feature), inferredClassifier).plain(),
                AstUtils.getTargetName(explicitType, expressionHelper)
            ),
            feature,
            AstPackage.Literals.CONCRETE_FEATURE__EXPRESSION
        );
    }

    /**
     * Finds the queries that select exactly the given class and whose target class is the explicit type or a sub class
     * of it.
     */
    private List<Query> findQueriesSelectingAssignableToType(
        ViewTypeDefinition viewType,
        Query explicitType,
        EClass inferredClass
    ) {
        return AstUtils.mapSourceClassesToQueries(viewType, expressionHelper)
            .getOrDefault(inferredClass, Set.of())
            .stream()
            .filter(query -> AstUtils.isSameOrSuperClassOf(explicitType, query))
            .toList();
    }

    /**
     * Whether no query selects exactly the inferred class with a matching target class, but a query that selects
     * instances of the class otherwise ({@code from extends} of a super class) has a target class that is the explicit
     * type or a sub class of it.
     */
    private boolean isSelectedByQueryAssignableToType(
        ViewTypeDefinition viewType,
        Query explicitType,
        EClass inferredClass
    ) {
        return AstUtils.getAllQueries(viewType).anyMatch(query ->
            AstUtils.canSelectInstancesOf(query, inferredClass, expressionHelper)
                && AstUtils.isSameOrSuperClassOf(explicitType, query)
        );
    }

    @Check
    public void checkFeatureNullability(ConcreteFeature feature) {
        if (feature.eContainer().eContainer() instanceof MainQuery mainQuery
            && !mainQuery.getSuperClasses().isEmpty()) {
            // checked by InheritanceValidator, because overriding features have the modifiers of the overridden feature
            return;
        }

        if (feature.getExpression() instanceof XMemberFeatureCall featureCall) {
            if (featureCall.isNullSafe() && isRequired(feature)) {
                warning(
                    "Nullable expression used to initialize non-nullable feature",
                    feature,
                    AstPackage.Literals.CONCRETE_FEATURE__EXPRESSION
                );
            }
        }
    }

    private boolean isRequired(ConcreteFeature feature) {
        EStructuralFeature copyFrom = null;
        if (feature.getOp() == FeatureOp.COPY) {
            try {
                copyFrom = expressionHelper.getFeatureOrNull(feature.getExpression());
            } catch (TypeResolutionException e) {
                return false; // ignore: will be handled by type checking
            }
        }
        // we only care about the lower bound, so it does not matter what we pass for `inferredIsMany`
        var options = AQRFeatureOptionsBuilder.build(feature, copyFrom, false);
        return options.isRequired();
    }

    @Check
    public void checkAmbiguousImplicitFeatureTypes(ViewTypeDefinition viewType) {
        var typeResolver = new FeatureTypeResolver(viewType, expressionHelper);

        var alreadyChecked = new HashSet<EClass>(); // to prevent infinite recursion because of cyclic references
        AstUtils.getAllQueries(viewType)
            .forEach(q -> checkQuery(q, typeResolver, alreadyChecked));
    }

    private void checkQuery(Query query, FeatureTypeResolver typeResolver, HashSet<EClass> alreadyChecked) {
        var body = AstUtils.getBody(query);
        if (body == null) {
            // a query without body and either no source or a source with joins is not allowed,
            // but skip here because this is handled elsewhere
            var sourceType = AstUtils.getCopiedSourceClass(query, expressionHelper);
            if (sourceType != null) {
                checkCopiedClass(sourceType, typeResolver, query, alreadyChecked);
            }
        } else if (body instanceof ConcreteBody concreteBody) {
            concreteBody.getFeatures().stream()
                .filter(f -> f.getType() == null) // explicit type -> not ambiguous
                .filter(f -> f.getSubQuery() == null) // subquery -> not ambiguous
                .forEach(f -> checkImplicitFeatureType(f, typeResolver, alreadyChecked));
        }
    }

    private void checkImplicitFeatureType(
        ConcreteFeature feature,
        FeatureTypeResolver typeResolver,
        HashSet<EClass> alreadyChecked
    ) {
        var type = typeResolver.resolve(feature);
        switch (type) {
            case ImplicitReferenceType(var sourceClass) -> { // implicit copy of target class
                checkCopiedClass(
                    sourceClass,
                    typeResolver,
                    (Query) feature.eContainer().eContainer(),
                    alreadyChecked
                );
            }
            case AmbiguousReferenceType(var sourceClass, var candidates) -> error(
                "Ambiguous target class for source class %s. Possible candidates: %s".formatted(
                    formatClassifier(AstUtils.getViewType(feature), sourceClass).quoted(),
                    candidates.stream()
                        .map(q -> AstUtils.getTargetName(q, expressionHelper))
                        .sorted()
                        .collect(Collectors.joining(", "))
                ),
                feature,
                AstPackage.Literals.CONCRETE_FEATURE__EXPRESSION
            );
            case QueryReferenceType(var query) -> {
                if (query instanceof ConcreteMainQuery mainQuery && mainQuery.getSource() != null) {
                    if (!mainQuery.getSource().getJoins().isEmpty()) {
                        warning(
                            ("Inferred type '%s' is a query with join which might be unintended "
                                + "and can lead to errors during transformation. "
                                + "Use explicit type to clarify the intended type.").formatted(
                                AstUtils.getTargetName(mainQuery)),
                            feature,
                            AstPackage.Literals.CONCRETE_FEATURE__EXPRESSION
                        );
                    } else if (!mainQuery.getSource().getGroupingExpressions().isEmpty()) {
                        warning(
                            ("Inferred type '%s' is a query with group by which might be unintended "
                                + "and can lead to errors during transformation. "
                                + "Use explicit type to clarify the intended type.").formatted(
                                AstUtils.getTargetName(mainQuery)),
                            feature,
                            AstPackage.Literals.CONCRETE_FEATURE__EXPRESSION
                        );
                    }
                }
            }
            case null, default -> {}
        }
    }

    private void checkCopiedClass(
        EClass clazz,
        FeatureTypeResolver typeResolver,
        Query cause,
        HashSet<EClass> alreadyChecked
    ) {
        var wasAlreadyChecked = !alreadyChecked.add(clazz);
        if (wasAlreadyChecked) {
            return;
        }

        var viewType = AstUtils.getViewType(cause);
        for (var reference : clazz.getEAllReferences()) {
            var type = typeResolver.resolveSourceClass(reference.getEReferenceType());
            switch (type) {
                case ImplicitReferenceType implicitType -> { // -> implicit copy of target class
                    checkCopiedClass(reference.getEReferenceType(), typeResolver, cause, alreadyChecked);
                }
                case AmbiguousReferenceType ambiguousType -> error(
                    ("Ambiguous target class for source class %s while copying reference %s. "
                        + "Possible candidates: %s").formatted(
                        formatClassifier(viewType, reference.getEReferenceType()).quoted(),
                        formatClassifier(viewType, clazz).quotedWithMember(reference.getName()),
                        ambiguousType.candidates().stream()
                            .map(q -> AstUtils.getTargetName(q, expressionHelper))
                            .sorted()
                            .collect(Collectors.joining(", "))
                    ),
                    cause,
                    null
                );
                case QueryReferenceType(var query) -> {
                    if (query instanceof ConcreteMainQuery mainQuery && mainQuery.getSource() != null) {
                        if (!mainQuery.getSource().getJoins().isEmpty()) {
                            var inferredFrom = mainQuery.getSource().getFrom().getClazz();
                            warning(
                                ("Inferred target class '%s' for source class %s while copying reference %s is "
                                    + "a query with join which might be unintended "
                                    + "and can lead to errors during transformation. "
                                    + "Use explicit type to clarify the intended type.").formatted(
                                    AstUtils.getTargetName(mainQuery),
                                    formatClassifier(viewType, inferredFrom).quoted(),
                                    formatClassifier(viewType, clazz).quotedWithMember(reference.getName())
                                ),
                                cause,
                                null
                            );
                        } else if (!mainQuery.getSource().getGroupingExpressions().isEmpty()) {
                            var inferredFrom = mainQuery.getSource().getFrom().getClazz();
                            warning(
                                ("Inferred target class '%s' for source class %s while copying reference %s is "
                                    + "a query with group by which might be unintended "
                                    + "and can lead to errors during transformation. "
                                    + "Use explicit type to clarify the intended type.").formatted(
                                    AstUtils.getTargetName(mainQuery),
                                    formatClassifier(viewType, inferredFrom).quoted(),
                                    formatClassifier(viewType, clazz).quotedWithMember(reference.getName())
                                ),
                                cause,
                                null
                            );
                        }
                    }
                }
                default -> {}
            }
        }
    }

    @Check
    public void checkRootFeatureCollision(ConcreteMainQuery mainQuery) {
        if (!mainQuery.isRoot() || mainQuery.getBody() == null) {
            return;
        }

        var viewType = AstUtils.getViewType(mainQuery);
        var queryNames = AstUtils.getAllQueries(viewType)
            .filter(query -> AstUtils.hasRootReference(query, expressionHelper))
            .map(query -> AstUtils.getTargetName(query, expressionHelper));
        // implicit classes of abstract source classes are abstract
        var implicitClassNames = implicitClassCache.getImplicitClasses(viewType).keySet().stream()
            .filter(sourceClass -> !sourceClass.isAbstract())
            .map(EClass::getName);
        var allNames = Stream.concat(queryNames, implicitClassNames)
            .map(Formatting::formatRootReferenceName)
            .collect(Collectors.toSet());

        for (var feature : mainQuery.getBody().getFeatures()) {
            if (allNames.contains(feature.getName())) {
                error(
                    "Feature name collides with implicit root containment reference.",
                    feature,
                    AstPackage.Literals.FEATURE__NAME
                );
            }
        }
    }

}
