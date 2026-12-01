package org.nasdanika.sdk.roadmap.runtime.common.flow;

import java.util.Objects;
import java.util.concurrent.Executor;
import java.util.concurrent.Flow;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * The publisher half of a {@link ScalarBinding}: a subscriber's slot is one flag that says "changed
 * since you last looked", and a subscriber with demand is given the value as it is <i>then</i>, read
 * with {@link #get()}. A source that changes a thousand times between two requests costs a thousand
 * writes of one flag, and one delivery.
 *
 * <p>
 * This is the collection case taken to the limit: every change of a scalar is a reset, so only the
 * latest one matters.
 *
 * @param <T> The type of the value
 */
public abstract class AbstractScalarBinding<T> extends AbstractPublisher<T> implements ScalarBinding<T> {

	private static final Object NONE = new Object();

	/**
	 * @param executor Delivers signals to subscribers. Null to deliver on the thread that made the change
	 */
	protected AbstractScalarBinding(Executor executor) {
		super(executor);
	}

	@Override
	protected Slot createSlot(Flow.Subscriber<? super T> subscriber) {
		return new ScalarSlot(subscriber);
	}

	private final class ScalarSlot extends Slot {

		private final AtomicBoolean dirty = new AtomicBoolean(true); // The value at subscription is the first item
		private Object last = NONE; // Touched only by the drain loop

		ScalarSlot(Flow.Subscriber<? super T> subscriber) {
			super(subscriber);
		}

		@Override
		protected void signal() {
			dirty.set(true);
			super.signal();
		}

		// tag::poll[]
		@Override
		protected T poll() {
			if (dirty.compareAndSet(true, false)) {
				T value = Objects.requireNonNull(get(), "A binding's value is never null");
				if (!value.equals(last)) { // <1>
					last = value;
					return value;
				}
			}
			return null;
		}
		// end::poll[]

	}

}
