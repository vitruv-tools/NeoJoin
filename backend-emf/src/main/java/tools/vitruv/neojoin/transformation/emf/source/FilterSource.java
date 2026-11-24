package tools.vitruv.neojoin.transformation.emf.source;

import static tools.vitruv.neojoin.transformation.emf.source.SourceUtil.evaluateAndFilterByCondition;

import java.util.stream.Stream;
import org.eclipse.xtext.xbase.XExpression;
import tools.vitruv.neojoin.transformation.emf.ExpressionEvaluator;
import tools.vitruv.neojoin.transformation.emf.InstanceTuple;
import tools.vitruv.neojoin.transformation.emf.TransformatorException;
import tools.vitruv.neojoin.common.Result;

/**
 * Filters objects from the given instance source with the given expression.
 */
public class FilterSource implements InstanceSource {

    private final XExpression expression;
    private final InstanceSource inner;
    private final ExpressionEvaluator evaluator;

    public FilterSource(XExpression expression, InstanceSource inner, ExpressionEvaluator evaluator) {
        this.expression = expression;
        this.inner = inner;
        this.evaluator = evaluator;
    }

    @Override
    public Stream<Result<InstanceTuple, TransformatorException>> get() {
        return inner.get()
            .flatMap(evaluateAndFilterByCondition(tuple ->
                        evaluator.createContext(tuple, null).evaluateCondition(expression)));
    }

}
