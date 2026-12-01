package org.nasdanika.sdk.roadmap.runtime.common.flow;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executor;
import java.util.concurrent.Flow;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

/**
 * The delivery half of bindings and reactive collections: subscribers, each with a slot that holds
 * what it has not been told yet, and delivery through an executor.
 *
 * <h2>Back pressure is coalescing, not blocking</h2>
 *
 * A source records a change in each slot and calls {@link #changed()}, which schedules delivery and
 * returns. It never waits for a subscriber, so a setter inside an EMF notification is never held
 * back. When a subscriber has demand, its slot is asked for the next item with
 * {@link Slot#poll()}. What a slot keeps between deliveries is the subclass's choice, and it is
 * bounded: a scalar keeps one flag, and a collection keeps its changes until they outgrow the
 * collection, and then a reset.
 *
 * <h2>The executor is the realm</h2>
 *
 * Signals to a subscriber are delivered by tasks handed to the executor, one at a time per
 * subscriber. With a {@link org.nasdanika.sdk.runtime.common.flow.Pump} as the executor, every
 * signal is a pump task: it runs in the OpenTelemetry context that was current when the change was
 * made, and nothing is delivered until somebody pumps, which is how a frame loop sets the pace.
 * Without an executor, signals are delivered on the thread that made the change.
 *
 * @param <E> The type of the items
 */
public abstract class AbstractPublisher<E> implements Flow.Publisher<E> {

	private final Executor executor;
	private final List<Slot> slots = new CopyOnWriteArrayList<>();
	private final AtomicBoolean closed = new AtomicBoolean();

	/**
	 * @param executor Delivers signals to subscribers. Null to deliver on the thread that made the change
	 */
	protected AbstractPublisher(Executor executor) {
		this.executor = executor == null ? Runnable::run : executor;
	}

	/**
	 * @return A slot for a new subscriber, holding the first item it is owed
	 */
	protected abstract Slot createSlot(Flow.Subscriber<? super E> subscriber);

	/**
	 * Tells every subscriber that there may be something new for it. Never blocks, and may be called
	 * from any thread.
	 */
	protected void changed() {
		for (Slot slot: slots) {
			slot.signal();
		}
	}

	/**
	 * Visits the slots of the current subscribers, for a source that records a change in each.
	 */
	protected void forEachSlot(Consumer<? super Slot> action) {
		slots.forEach(action);
	}

	/**
	 * Called once, by the first {@link #close()}, before subscribers are completed. Release what the
	 * publisher holds upstream here.
	 */
	protected void onClose() {

	}

	public boolean isClosed() {
		return closed.get();
	}

	// tag::close[]
	public void close() {
		if (closed.compareAndSet(false, true)) {
			onClose();
			for (Slot slot: slots) {
				slot.complete();
			}
		}
	}
	// end::close[]

	@Override
	public void subscribe(Flow.Subscriber<? super E> subscriber) {
		Objects.requireNonNull(subscriber, "subscriber");
		Slot slot = createSlot(subscriber);
		slots.add(slot); // Before onSubscribe, so that a change made during it is not missed
		subscriber.onSubscribe(slot);
		if (isClosed()) {
			slot.complete();
		}
	}

	/**
	 * @return The number of current subscribers
	 */
	public int getSubscriberCount() {
		return slots.size();
	}

	/**
	 * A subscriber's subscription, and what it has not been told yet.
	 */
	protected abstract class Slot implements Flow.Subscription {

		private final Flow.Subscriber<? super E> subscriber;
		private final AtomicLong requested = new AtomicLong();
		private final AtomicInteger wip = new AtomicInteger();
		private volatile boolean cancelled;
		private volatile boolean completing;
		private volatile Throwable failure;

		// Touched only by the drain loop
		private boolean done;

		protected Slot(Flow.Subscriber<? super E> subscriber) {
			this.subscriber = subscriber;
		}

		/**
		 * Takes the next item this subscriber is owed. Called by the drain loop only, one call at a time
		 * per slot, and only when the subscriber has demand.
		 *
		 * @return The item, or null if there is nothing new
		 */
		protected abstract E poll();

		@Override
		public void request(long n) {
			if (n <= 0) {
				failure = new IllegalArgumentException("Demand must be positive: " + n);
			} else {
				requested.accumulateAndGet(n, (current, more) -> current + more < 0 ? Long.MAX_VALUE : current + more);
			}
			schedule();
		}

		@Override
		public void cancel() {
			cancelled = true;
			slots.remove(this);
		}

		/**
		 * Schedules delivery. A subclass that keeps a flag sets it, then calls this.
		 */
		protected void signal() {
			schedule();
		}

		void complete() {
			completing = true;
			schedule();
		}

		/**
		 * At most one drain task per subscriber is queued or running: signals that arrive meanwhile
		 * are counted, and the running task goes around again.
		 */
		private void schedule() {
			if (wip.getAndIncrement() == 0) {
				executor.execute(this::drain);
			}
		}

		private void drain() {
			int missed = 1;
			do {
				try {
					step();
				} catch (Throwable e) {
					// A subscriber that throws has broken the contract: it is dropped, and the failure goes to
					// whoever runs the task, the setter or the pump
					cancelled = true;
					slots.remove(this);
					wip.set(0);
					throw e;
				}
				missed = wip.addAndGet(-missed);
			} while (missed != 0);
		}

		// tag::step[]
		private void step() {
			if (done || cancelled) {
				return;
			}
			Throwable error = failure;
			if (error != null) {
				end();
				subscriber.onError(error);
				return;
			}
			while (requested.get() > 0 && !cancelled) {
				E item;
				try {
					item = poll(); // <1>
				} catch (RuntimeException e) {
					end();
					subscriber.onError(e);
					return;
				}
				if (item == null) {
					break;
				}
				if (requested.get() != Long.MAX_VALUE) {
					requested.decrementAndGet();
				}
				subscriber.onNext(item);
			}
			if (completing && !done && !cancelled) {
				end();
				subscriber.onComplete();
			}
		}
		// end::step[]

		private void end() {
			done = true;
			slots.remove(this);
		}

	}

}
