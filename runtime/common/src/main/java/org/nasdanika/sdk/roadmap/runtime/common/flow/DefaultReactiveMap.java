package org.nasdanika.sdk.roadmap.runtime.common.flow;

import java.util.AbstractMap;
import java.util.AbstractSet;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executor;
import java.util.concurrent.Flow;

import org.nasdanika.sdk.roadmap.runtime.common.flow.ReactiveMap.MapChange;

/**
 * A {@link ReactiveMap} backed by a {@link LinkedHashMap}. Every change is recorded with each
 * publisher attached to the map: its own, which publishes one change at a time, and the publisher of a
 * {@link MapBinding}, which publishes batches.
 */
final class DefaultReactiveMap<K, V> extends AbstractMap<K, V> implements ReactiveMap<K, V> {

	private static final String NULL_KEY = "A reactive map holds no null keys";
	private static final String NULL_VALUE = "A reactive map holds no null values";

	private final Map<K, V> entries = new LinkedHashMap<>();
	private final List<ChangePublisher<MapChange<K, V>, ?>> publishers = new CopyOnWriteArrayList<>();
	private final ChangePublisher<MapChange<K, V>, MapChange<K, V>> changes;

	DefaultReactiveMap(Map<? extends K, ? extends V> initial, Executor executor) {
		initial.forEach((key, value) -> entries.put(Objects.requireNonNull(key, NULL_KEY), Objects.requireNonNull(value, NULL_VALUE)));
		changes = new ChangePublisher<>(this, this::reset, ChangePublisher::single, executor);
		publishers.add(changes);
	}

	/**
	 * The changes that rebuild the map from nothing. The caller holds the lock.
	 */
	List<MapChange<K, V>> reset() {
		List<MapChange<K, V>> reset = new ArrayList<>(entries.size() + 1);
		reset.add(new MapChange.Clear<>());
		entries.forEach((key, value) -> reset.add(new MapChange.Put<>(key, value)));
		return reset;
	}

	void attach(ChangePublisher<MapChange<K, V>, ?> publisher) {
		publishers.add(publisher);
	}

	void detach(ChangePublisher<MapChange<K, V>, ?> publisher) {
		publishers.remove(publisher);
	}

	private void record(MapChange<K, V> change) {
		for (ChangePublisher<MapChange<K, V>, ?> publisher: publishers) {
			publisher.record(change, entries.size() + 1);
		}
	}

	private void deliver() {
		for (ChangePublisher<MapChange<K, V>, ?> publisher: publishers) {
			publisher.deliver();
		}
	}

	@Override
	public void subscribe(Flow.Subscriber<? super MapChange<K, V>> subscriber) {
		changes.subscribe(subscriber);
	}

	@Override
	public synchronized V get(Object key) {
		return entries.get(key);
	}

	@Override
	public synchronized boolean containsKey(Object key) {
		return entries.containsKey(key);
	}

	@Override
	public synchronized int size() {
		return entries.size();
	}

	@Override
	public V put(K key, V value) {
		Objects.requireNonNull(key, NULL_KEY);
		Objects.requireNonNull(value, NULL_VALUE);
		V old;
		synchronized (this) {
			old = entries.put(key, value);
			if (value.equals(old)) {
				return old;
			}
			record(new MapChange.Put<>(key, value));
		}
		deliver();
		return old;
	}

	@Override
	@SuppressWarnings("unchecked")
	public V remove(Object key) {
		V old;
		synchronized (this) {
			if (key == null || !entries.containsKey(key)) {
				return null;
			}
			old = entries.remove(key);
			record(new MapChange.Remove<>((K) key)); // A key that was in the map is a K
		}
		deliver();
		return old;
	}

	@Override
	public void clear() {
		synchronized (this) {
			if (entries.isEmpty()) {
				return;
			}
			entries.clear();
			record(new MapChange.Clear<>());
		}
		deliver();
	}

	@Override
	public Set<Entry<K, V>> entrySet() {
		return new AbstractSet<>() {

			@Override
			public Iterator<Entry<K, V>> iterator() {
				return new EntryIterator();
			}

			@Override
			public int size() {
				return DefaultReactiveMap.this.size();
			}

		};
	}

	/**
	 * Iterates over the entries, and removes and sets through the map, so that those changes are
	 * published too.
	 */
	private final class EntryIterator implements Iterator<Entry<K, V>> {

		private final Iterator<Entry<K, V>> iterator = entries.entrySet().iterator();
		private Entry<K, V> current;

		@Override
		public boolean hasNext() {
			return iterator.hasNext();
		}

		@Override
		public Entry<K, V> next() {
			current = iterator.next();
			return new SimpleEntry<>(current) {

				private static final long serialVersionUID = 1L;

				@Override
				public V setValue(V value) {
					super.setValue(value);
					return put(getKey(), value); // Replacing a value does not change the structure, so iteration goes on
				}

			};
		}

		@Override
		public void remove() {
			if (current == null) {
				throw new IllegalStateException();
			}
			synchronized (DefaultReactiveMap.this) {
				iterator.remove();
				record(new MapChange.Remove<>(current.getKey()));
				current = null;
			}
			deliver();
		}

	}

}
