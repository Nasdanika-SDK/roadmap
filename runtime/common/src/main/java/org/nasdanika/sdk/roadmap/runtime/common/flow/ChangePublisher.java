package org.nasdanika.sdk.roadmap.runtime.common.flow;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.concurrent.Flow;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Publishes the changes of a reactive collection. A subscriber's slot keeps the changes it has not
 * been told about, and when they outgrow the collection it keeps a reset instead: a clear followed
 * by the whole content, read when the subscriber next has demand. So a slow subscriber costs at most
 * a copy of the collection, never an unbounded backlog.
 *
 * <p>
 * The collection owns the lock. It records a change in every slot while holding it, and calls
 * {@link #deliver()} after releasing it, so that no subscriber is called under the lock.
 *
 * @param <C> The type of a change
 * @param <I> The type of an item: one change, or a batch of them
 */
class ChangePublisher<C, I> extends AbstractPublisher<I> {

	private final Object lock;
	private final Supplier<List<C>> reset;
	private final Function<Deque<C>, I> take;

	/**
	 * @param lock The collection's lock, held while changes are recorded and taken
	 * @param reset The changes that rebuild the collection from nothing, a clear first. Called holding the lock
	 * @param take Takes the next item from what a subscriber has not been told. Called holding the lock, never on an empty deque
	 * @param executor Delivers to subscribers. Null to deliver on the thread that made the change
	 */
	ChangePublisher(Object lock, Supplier<List<C>> reset, Function<Deque<C>, I> take, Executor executor) {
		super(executor);
		this.lock = lock;
		this.reset = reset;
		this.take = take;
	}

	/**
	 * Takes one change at a time.
	 */
	static <C> C single(Deque<C> pending) {
		return pending.poll();
	}

	/**
	 * Takes every pending change as one batch.
	 */
	static <C> List<C> batch(Deque<C> pending) {
		List<C> batch = List.copyOf(pending);
		pending.clear();
		return batch;
	}

	/**
	 * Records a change for every subscriber. The caller holds the lock.
	 *
	 * @param limit The length of a reset after the change: the size of the collection, plus one for the clear
	 */
	@SuppressWarnings("unchecked")
	void record(C change, int limit) {
		forEachSlot(slot -> ((ChangeSlot) slot).add(change, limit));
	}

	/**
	 * Schedules delivery of what was recorded. The caller does not hold the lock.
	 */
	void deliver() {
		changed();
	}

	@Override
	protected Slot createSlot(Flow.Subscriber<? super I> subscriber) {
		return new ChangeSlot(subscriber);
	}

	private final class ChangeSlot extends Slot {

		// Guarded by the lock
		private final Deque<C> pending = new ArrayDeque<>();
		private boolean resetPending = true; // The first item brings the subscriber up to date

		ChangeSlot(Flow.Subscriber<? super I> subscriber) {
			super(subscriber);
		}

		// tag::add[]
		void add(C change, int limit) {
			if (resetPending) {
				return; // <1>
			}
			pending.add(change);
			if (pending.size() > limit) {
				pending.clear(); // <2>
				resetPending = true;
			}
		}
		// end::add[]

		@Override
		protected I poll() {
			synchronized (lock) {
				if (resetPending) {
					resetPending = false;
					pending.clear();
					pending.addAll(reset.get());
				}
				return pending.isEmpty() ? null : take.apply(pending);
			}
		}

	}

}
