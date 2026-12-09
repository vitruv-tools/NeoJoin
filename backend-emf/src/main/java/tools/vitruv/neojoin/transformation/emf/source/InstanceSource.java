package tools.vitruv.neojoin.transformation.emf.source;

import tools.vitruv.neojoin.transformation.emf.InstanceTuple;

import java.util.function.Supplier;
import java.util.stream.Stream;
import tools.vitruv.neojoin.transformation.emf.TransformatorException;
import tools.vitruv.neojoin.common.Result;

/**
 * An instance source provides a stream of {@link InstanceTuple instance tuples}.
 *
 * @see #get()
 */
public interface InstanceSource extends Supplier<Stream<Result<InstanceTuple, TransformatorException>>> {}
