package org.nasdanika.sdk.roadmap.runtime.common.flow;

import java.util.AbstractList;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.RandomAccess;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executor;
import java.util.concurrent.Flow;

import org.nasdanika.sdk.roadmap.runtime.common.flow.ReactiveList.ListChange;

/**
 * A {@link ReactiveList} backed by an {@link ArrayList}. Every change is recorded with each
 * publisher attached to the list: its own, which publishes one change at a time, and the publisher of
 * a {@link ListBinding}, which publishes batches.
 */
final class DefaultReactiveList<E> extends AbstractList<E> implements ReactiveList<E>, RandomAccess {

	private static final String NULL_ELEMENT = "A reactive list holds no nulls";

	private final List<E> elements = new ArrayList<>();
	private final List<ChangePublisher<ListChange<E>, ?>> publishers = new CopyOnWriteArrayList<>();
	private final ChangePublisher<ListChange<E>, ListChange<E>> changes;

	DefaultReactiveList(Collection<? extends E> initial, Executor executor) {
		for (E element: initial) {
			elements.add(Objects.requireNonNull(element, NULL_ELEMENT));
		}
		changes = new ChangePublisher<>(this, this::reset, ChangePublisher::single, executor);
		publishers.add(changes);
	}

	/**
	 * The changes that rebuild the list from nothing. The caller holds the lock.
	 */
	List<ListChange<E>> reset() {
		List<ListChange<E>> reset = new ArrayList<>(elements.size() + 1);
		reset.add(new ListChange.Clear<>());
		for (int i = 0; i < elements.size(); ++i) {
			reset.add(new ListChange.Add<>(i, elements.get(i)));
		}
		return reset;
	}

	void attach(ChangePublisher<ListChange<E>, ?> publisher) {
		publishers.add(publisher);
	}

	void detach(ChangePublisher<ListChange<E>, ?> publisher) {
		publishers.remove(publisher);
	}

	private void record(ListChange<E> change) {
		for (ChangePublisher<ListChange<E>, ?> publisher: publishers) {
			publisher.record(change, elements.size() + 1);
		}
	}

	private void deliver() {
		for (ChangePublisher<ListChange<E>, ?> publisher: publishers) {
			publisher.deliver();
		}
	}

	@Override
	public void subscribe(Flow.Subscriber<? super ListChange<E>> subscriber) {
		changes.subscribe(subscriber);
	}

	@Override
	public synchronized E get(int index) {
		return elements.get(index);
	}

	@Override
	public synchronized int size() {
		return elements.size();
	}

	@Override
	public E set(int index, E element) {
		Objects.requireNonNull(element, NULL_ELEMENT);
		E old;
		synchronized (this) {
			old = elements.set(index, element);
			if (element.equals(old)) {
				return old;
			}
			record(new ListChange.Set<>(index, element));
		}
		deliver();
		return old;
	}

	@Override
	public boolean add(E element) {
		Objects.requireNonNull(element, NULL_ELEMENT);
		synchronized (this) {
			elements.add(element);
			++modCount;
			record(new ListChange.Add<>(elements.size() - 1, element));
		}
		deliver();
		return true;
	}

	@Override
	public void add(int index, E element) {
		Objects.requireNonNull(element, NULL_ELEMENT);
		synchronized (this) {
			elements.add(index, element);
			++modCount;
			record(new ListChange.Add<>(index, element));
		}
		deliver();
	}

	@Override
	public E remove(int index) {
		E old;
		synchronized (this) {
			old = elements.remove(index);
			++modCount;
			record(new ListChange.Remove<>(index));
		}
		deliver();
		return old;
	}

	@Override
	public E move(int from, int to) {
		E element;
		synchronized (this) {
			Objects.checkIndex(to, elements.size());
			element = elements.remove(from);
			elements.add(to, element);
			if (from == to) {
				return element;
			}
			++modCount;
			record(new ListChange.Move<>(from, to));
		}
		deliver();
		return element;
	}

	@Override
	public void clear() {
		synchronized (this) {
			if (elements.isEmpty()) {
				return;
			}
			elements.clear();
			++modCount;
			record(new ListChange.Clear<>());
		}
		deliver();
	}

}
