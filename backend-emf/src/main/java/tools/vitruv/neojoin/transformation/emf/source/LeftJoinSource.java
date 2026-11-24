package tools.vitruv.neojoin.transformation.emf.source;

import static tools.vitruv.neojoin.transformation.emf.source.SourceUtil.joinAndFilterByCondition;
import tools.vitruv.neojoin.common.Utils;
import tools.vitruv.neojoin.model.AQRJoin;
import tools.vitruv.neojoin.transformation.emf.ExpressionEvaluator;
import tools.vitruv.neojoin.transformation.emf.InstanceTuple;
import tools.vitruv.neojoin.transformation.emf.TransformatorException;
import tools.vitruv.neojoin.common.Result;

import java.util.stream.Stream;

/**
 * Implements a left join between the given left and right instance sources.
 */
public class LeftJoinSource extends AbstractJoinSource {

    public LeftJoinSource(InstanceSource left, FromSource right, AQRJoin join, ExpressionEvaluator evaluator) {
        super(left, right, join, evaluator);
    }

    @Override
    public Stream<Result<InstanceTuple, TransformatorException>> get() {
        return leftSource.get()
            .flatMap(left -> {
                var joinAndFilter = joinAndFilterByCondition(rightSource, this::evaluateConditions);
                var results = joinAndFilter.apply(left);

                return Utils.defaultIfEmpty(results, () -> left.map(it -> new InstanceTuple(it, null)) );
            });
    }

}
