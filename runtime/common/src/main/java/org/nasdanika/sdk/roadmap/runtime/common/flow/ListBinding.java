package org.nasdanika.sdk.roadmap.runtime.common.flow;

import java.util.List;

/**
 * A binding of a {@link ReactiveList}.
 *
 * <p>
 * Its value is the list, which can be read and changed. Its items are batches of the list's changes:
 * the first batch is a reset, a clear followed by the list at subscription, and each batch after it
 * holds the changes made since the subscriber last looked. A subscriber that needs each change on its
 * own subscribes to the list instead.
 *
 * <p>
 * Closing the binding completes its subscribers and stops publishing batches. The list stays as it
 * is, and its own subscribers are not affected.
 *
 * @param <E> The type of the elements
 */
// tag::list-binding[]
public interface ListBinding<E>
		extends Binding<ReactiveList<E>, List<ReactiveList.ListChange<E>>> {

}
// end::list-binding[]
