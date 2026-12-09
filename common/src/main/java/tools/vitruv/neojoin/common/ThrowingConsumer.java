package tools.vitruv.neojoin.common;

@FunctionalInterface
public interface ThrowingConsumer<A, E extends Throwable> {

    public void accept(A a) throws E;
}
