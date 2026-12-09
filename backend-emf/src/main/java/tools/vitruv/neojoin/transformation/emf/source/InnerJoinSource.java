package tools.vitruv.neojoin.transformation.emf.source;

import tools.vitruv.neojoin.model.AQRJoin;
import tools.vitruv.neojoin.transformation.emf.ExpressionEvaluator;
import tools.vitruv.neojoin.transformation.emf.InstanceTuple;
import tools.vitruv.neojoin.transformation.emf.TransformatorException;
import tools.vitruv.neojoin.common.Result;

import java.util.stream.Stream;

import static tools.vitruv.neojoin.transformation.emf.source.SourceUtil.joinAndFilterByCondition;

/**
 * Implements an inner join between the given left and right instance sources.
 */
public class InnerJoinSource extends AbstractJoinSource {

    public InnerJoinSource(InstanceSource left, FromSource right, AQRJoin join, ExpressionEvaluator evaluator) {
        super(left, right, join, evaluator);
    }

    @Override
    public Stream<Result<InstanceTuple, TransformatorException>> get() {
        return leftSource.get()
            .flatMap(joinAndFilterByCondition(rightSource, this::evaluateConditions));
    }

}
