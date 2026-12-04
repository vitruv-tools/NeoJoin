package tools.vitruv.neojoin.common;

@FunctionalInterface
public interface ThrowingBiFunction<A, B, R, E extends Throwable> {

    public R apply(A a, B b) throws E;
}
