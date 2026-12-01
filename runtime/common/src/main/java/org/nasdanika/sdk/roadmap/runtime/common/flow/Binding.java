package org.nasdanika.sdk.roadmap.runtime.common.flow;

import java.util.concurrent.Flow;
import java.util.function.Supplier;

import org.nasdanika.sdk.runtime.common.Closeable;

/**
 * A value that can be read now and followed as it changes.
 *
 * <ul>
 * <li>{@link #get()} is the value now. A static render, such as Markdown, calls it and never
 * subscribes.</li>
 * <li>{@link #subscribe(Flow.Subscriber)} delivers an item that brings the subscriber up to date with
 * the value at subscription, then items that say what changed. Items are <b>coalesced</b>: a
 * subscriber that asks for one item at a time gets one item that covers everything that changed
 * since it last looked, and never a backlog.</li>
 * <li>{@link #close()} ends the binding: it completes its subscribers and releases whatever it
 * holds upstream. It is idempotent, and {@code get()} keeps returning the last value, so a finished
 * session can still be rendered.</li>
 * </ul>
 *
 * <p>
 * What an item is depends on the kind of binding. For a {@link ScalarBinding} the item is the value
 * itself, and the latest value covers every change before it. For a {@link ListBinding} or a
 * {@link MapBinding} the item is a batch of changes, and the first batch starts with a clear, which
 * makes it a reset.
 *
 * <p>
 * Neither the value nor an item is ever null, because {@link Flow} forbids null items. A value that
 * can be absent is a binding of {@link java.util.Optional}.
 *
 * @param <T> The type of the value
 * @param <E> The type of the items a subscriber receives
 */
// tag::binding[]
public interface Binding<T, E> extends Supplier<T>, Flow.Publisher<E>, Closeable {

	/**
	 * @return true once {@link #close()} was called, or the binding this one follows ended
	 */
	boolean isClosed();

}
// end::binding[]
