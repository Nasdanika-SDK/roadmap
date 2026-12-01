package org.nasdanika.sdk.roadmap.runtime.common.flow;

import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.Executor;
import java.util.concurrent.Flow;

/**
 * A list that publishes its changes, one at a time.
 *
 * <p>
 * The first changes a subscriber receives are a reset: a {@link ListChange.Clear} followed by an
 * {@link ListChange.Add} for each element, which is the list at subscription. Each change after that
 * is one change of the list, in order. A subscriber that applies them to an empty list of its own
 * keeps a copy that is equal to this one each time it has caught up.
 *
 * <p>
 * Changes are coalesced: a subscriber that falls behind by more changes than a reset would take is
 * given a reset instead of the backlog.
 *
 * <p>
 * A setter that changes nothing, such as setting an element equal to the one there, publishes
 * nothing. The list holds no nulls, since an element is published and {@link Flow} forbids null
 * items. Its methods are synchronized on the list. Iteration is not, as for
 * {@link java.util.Collections#synchronizedList(List)}: a thread that iterates while another changes
 * the list synchronizes on it.
 *
 * @param <E> The type of the elements
 */
public interface ReactiveList<E> extends List<E>, Flow.Publisher<ReactiveList.ListChange<E>> {

	/**
	 * Moves an element, as EMF's {@code EList.move} does.
	 *
	 * @param from The index of the element now
	 * @param to Its index afterwards
	 * @return The element moved
	 */
	E move(int from, int to);

	/**
	 * A change of a list. An index is a position in the list as it is when the change is applied,
	 * after the changes before it.
	 */
	sealed interface ListChange<E> {

		/**
		 * Applies the change to a copy of the list, which is all a target that patches what it shows
		 * needs to know.
		 */
		void applyTo(List<E> target);

		/** All elements were removed. A clear that starts a batch makes the batch a reset. */
		record Clear<E>() implements ListChange<E> {

			@Override
			public void applyTo(List<E> target) {
				target.clear();
			}

		}

		/** An element was inserted, shifting those at and after the index. */
		record Add<E>(int index, E element) implements ListChange<E> {

			public Add {
				Objects.requireNonNull(element, "element");
			}

			@Override
			public void applyTo(List<E> target) {
				target.add(index, element);
			}

		}

		/** An element was replaced, shifting nothing. */
		record Set<E>(int index, E element) implements ListChange<E> {

			public Set {
				Objects.requireNonNull(element, "element");
			}

			@Override
			public void applyTo(List<E> target) {
				target.set(index, element);
			}

		}

		/** An element was removed, shifting those after it. */
		record Remove<E>(int index) implements ListChange<E> {

			@Override
			public void applyTo(List<E> target) {
				target.remove(index);
			}

		}

		/** An element was moved: removed from one index and inserted at another. */
		record Move<E>(int from, int to) implements ListChange<E> {

			@Override
			public void applyTo(List<E> target) {
				target.add(to, target.remove(from));
			}

		}

	}

	/**
	 * @return An empty list that delivers to subscribers on the thread that changes it
	 */
	static <E> ReactiveList<E> create() {
		return create(List.of(), null);
	}

	/**
	 * @param initial The elements to start with, none of them null
	 * @param executor Delivers to subscribers, for example a {@link org.nasdanika.sdk.runtime.common.flow.Pump}. Null to deliver on the thread that changes the list
	 */
	static <E> ReactiveList<E> create(Collection<? extends E> initial, Executor executor) {
		return new DefaultReactiveList<>(initial, executor);
	}

}
