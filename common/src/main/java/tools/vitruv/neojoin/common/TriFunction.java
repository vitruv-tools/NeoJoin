
package tools.vitruv.neojoin.common;

@FunctionalInterface
public interface TriFunction<A, B, C, R> {

    public R apply(A a, B b, C c);
}
