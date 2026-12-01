package org.nasdanika.sdk.roadmap.runtime.common.flow;

/**
 * A binding whose items are its values.
 *
 * <p>
 * The first item is the value at subscription, and each item after it is a new value,
 * <b>coalesced to the latest</b>: a subscriber that asks for one item at a time gets the value as it
 * is when it asks, and never the values in between. A subscriber is not told about a value equal to
 * the last one it received.
 *
 * <p>
 * Because the first item is the value at subscription, there is no gap between reading the value
 * and starting to follow it. Kotlin's {@code StateFlow} and RxJava's {@code BehaviorSubject} work the
 * same way.
 *
 * @param <T> The type of the value
 */
// tag::scalar[]
public interface ScalarBinding<T> extends Binding<T, T> {

}
// end::scalar[]
