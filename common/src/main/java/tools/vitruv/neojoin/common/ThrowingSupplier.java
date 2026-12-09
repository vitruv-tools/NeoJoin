package tools.vitruv.neojoin.common;

@FunctionalInterface
public interface ThrowingSupplier<V, E extends Throwable> {

    public V supply() throws E;
}
