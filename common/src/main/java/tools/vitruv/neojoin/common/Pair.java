package tools.vitruv.neojoin.common;

import org.jspecify.annotations.Nullable;

/**
 * An immutable pair of two values.
 *
 * @param left  left or first value
 * @param right right or second value
 * @param <L>   type of left value
 * @param <R>   type of right value
 */
public record Pair<L extends @Nullable Object, R extends @Nullable Object>(
    L left,
    R right
) {

    public static <L extends @Nullable Object, R extends @Nullable Object> Pair<L, R> of(L left, R right) {
        return new Pair<L, R>(left, right);
    }
}
