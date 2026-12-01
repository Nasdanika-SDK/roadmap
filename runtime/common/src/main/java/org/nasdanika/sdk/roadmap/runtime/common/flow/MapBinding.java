package org.nasdanika.sdk.roadmap.runtime.common.flow;

import java.util.List;

/**
 * A binding of a {@link ReactiveMap}.
 *
 * <p>
 * Its value is the map, which can be read and changed. Its items are batches of the map's changes:
 * the first batch is a reset, a clear followed by the map at subscription, and each batch after it
 * holds the changes made since the subscriber last looked. A subscriber that needs each change on its
 * own subscribes to the map instead.
 *
 * <p>
 * Closing the binding completes its subscribers and stops publishing batches. The map stays as it
 * is, and its own subscribers are not affected.
 *
 * @param <K> The type of the keys
 * @param <V> The type of the values
 */
// tag::map-binding[]
public interface MapBinding<K, V>
		extends Binding<ReactiveMap<K, V>, List<ReactiveMap.MapChange<K, V>>> {

}
// end::map-binding[]
