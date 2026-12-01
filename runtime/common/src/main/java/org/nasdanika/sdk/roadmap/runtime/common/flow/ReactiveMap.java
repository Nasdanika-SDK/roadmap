package org.nasdanika.sdk.roadmap.runtime.common.flow;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.Executor;
import java.util.concurrent.Flow;

/**
 * A map that publishes its changes, one at a time.
 *
 * <p>
 * The first changes a subscriber receives are a reset: a {@link MapChange.Clear} followed by a
 * {@link MapChange.Put} for each entry, which is the map at subscription. Each change after that is
 * one change of the map, in order. A subscriber that applies them to an empty map of its own keeps
 * a copy that is equal to this one each time it has caught up.
 *
 * <p>
 * Changes are coalesced: a subscriber that falls behind by more changes than a reset would take is
 * given a reset instead of the backlog.
 *
 * <p>
 * A put of a value equal to the one there, or a removal of a key that is not there, publishes
 * nothing. The map holds no null keys or values. Entries keep the order in which their keys were
 * first put. Its methods are synchronized on the map, and iteration is not, as for
 * {@link java.util.Collections#synchronizedMap(Map)}.
 *
 * @param <K> The type of the keys
 * @param <V> The type of the values
 */
public interface ReactiveMap<K, V> extends Map<K, V>, Flow.Publisher<ReactiveMap.MapChange<K, V>> {

	/**
	 * A change of a map.
	 */
	sealed interface MapChange<K, V> {

		/**
		 * Applies the change to a copy of the map.
		 */
		void applyTo(Map<K, V> target);

		/** All entries were removed. A clear that starts a batch makes the batch a reset. */
		record Clear<K, V>() implements MapChange<K, V> {

			@Override
			public void applyTo(Map<K, V> target) {
				target.clear();
			}

		}

		/** A key was given a value, new or replacing the one it had. */
		record Put<K, V>(K key, V value) implements MapChange<K, V> {

			public Put {
				Objects.requireNonNull(key, "key");
				Objects.requireNonNull(value, "value");
			}

			@Override
			public void applyTo(Map<K, V> target) {
				target.put(key, value);
			}

		}

		/** A key was removed with its value. */
		record Remove<K, V>(K key) implements MapChange<K, V> {

			public Remove {
				Objects.requireNonNull(key, "key");
			}

			@Override
			public void applyTo(Map<K, V> target) {
				target.remove(key);
			}

		}

	}

	/**
	 * @return An empty map that delivers to subscribers on the thread that changes it
	 */
	static <K, V> ReactiveMap<K, V> create() {
		return create(Map.of(), null);
	}

	/**
	 * @param initial The entries to start with
	 * @param executor Delivers to subscribers, for example a {@link org.nasdanika.sdk.runtime.common.flow.Pump}. Null to deliver on the thread that changes the map
	 */
	static <K, V> ReactiveMap<K, V> create(Map<? extends K, ? extends V> initial, Executor executor) {
		return new DefaultReactiveMap<>(initial, executor);
	}

}
