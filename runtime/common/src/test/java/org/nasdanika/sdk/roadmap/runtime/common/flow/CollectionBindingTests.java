package org.nasdanika.sdk.roadmap.runtime.common.flow;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.nasdanika.sdk.roadmap.runtime.common.flow.BindingTests.each;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import org.junit.jupiter.api.Test;
import org.nasdanika.sdk.roadmap.runtime.common.flow.BindingTests.Collector;
import org.nasdanika.sdk.roadmap.runtime.common.flow.ReactiveList.ListChange;
import org.nasdanika.sdk.roadmap.runtime.common.flow.ReactiveList.ListChange.Add;
import org.nasdanika.sdk.roadmap.runtime.common.flow.ReactiveList.ListChange.Clear;
import org.nasdanika.sdk.roadmap.runtime.common.flow.ReactiveList.ListChange.Move;
import org.nasdanika.sdk.roadmap.runtime.common.flow.ReactiveList.ListChange.Remove;
import org.nasdanika.sdk.roadmap.runtime.common.flow.ReactiveMap.MapChange;
import org.nasdanika.sdk.runtime.common.flow.Pump;

/**
 * What a list or map binding promises, one promise per test. The roadmap book's chapter on bindings
 * includes its listings from here.
 */
class CollectionBindingTests {

	@Test
	void aListBindingStartsWithAResetAndThenSaysWhatChanged() {
		// tag::list-first[]
		ListBinding<String> chat = Bindings.listOf(List.of("Hello"));

		Collector<List<ListChange<String>>> view = new Collector<>(Long.MAX_VALUE);
		chat.subscribe(view); // <1>
		chat.get().add("How can I help?"); // <2>
		chat.get().set(0, "Hi");
		chat.get().set(0, "Hi"); // <3>

		assertThat(view.items).containsExactly(
				List.of(new Clear<>(), new Add<>(0, "Hello")),
				List.of(new Add<>(1, "How can I help?")),
				List.of(new ListChange.Set<>(0, "Hi")));
		// end::list-first[]
	}

	@Test
	void aSubscriberGetsOneBatchOfWhatChangedSinceItLooked() {
		// tag::list-batch[]
		Pump pump = new Pump();
		ListBinding<String> chat = Bindings.listOf(List.of("Hello", "How can I help?"), pump);
		Collector<List<ListChange<String>>> frame = new Collector<>(Long.MAX_VALUE);
		chat.subscribe(frame);
		pump.settle();

		chat.get().add("Thanks");
		chat.get().set(0, "Hi");
		chat.get().remove(1);
		assertThat(frame.items).hasSize(1); // <1>

		pump.settle(); // <2>
		assertThat(frame.items.get(1)).containsExactly(
				new Add<>(2, "Thanks"),
				new ListChange.Set<>(0, "Hi"),
				new Remove<>(1));
		assertThat(chat.get()).containsExactly("Hi", "Thanks");
		// end::list-batch[]
	}

	@Test
	void changesThatOutgrowTheListBecomeAReset() {
		// tag::list-reset[]
		ListBinding<Integer> window = Bindings.listOf(List.of());
		Collector<List<ListChange<Integer>>> frame = new Collector<>(1); // <1>
		window.subscribe(frame);

		for (int reading = 1; reading <= 1000; ++reading) {
			window.get().add(reading); // <2>
			if (window.get().size() > 3) {
				window.get().remove(0);
			}
		}

		frame.subscription.request(1); // <3>
		assertThat(frame.items.get(1)).containsExactly(
				new Clear<>(),
				new Add<>(0, 998),
				new Add<>(1, 999),
				new Add<>(2, 1000));
		// end::list-reset[]
	}

	@Test
	void aCopyThatAppliesTheChangesIsEqualToTheList() {
		Pump pump = new Pump();
		ListBinding<Integer> numbers = Bindings.listOf(List.of(1, 2, 3), pump);

		// tag::replica[]
		List<Integer> copy = new ArrayList<>();
		numbers.subscribe(each(batch -> batch.forEach(change -> change.applyTo(copy))));
		// end::replica[]
		List<Integer> eachChangeCopy = new ArrayList<>();
		numbers.get().subscribe(each(change -> change.applyTo(eachChangeCopy)));

		Random random = new Random(42);
		ReactiveList<Integer> list = numbers.get();
		for (int i = 0; i < 10_000; ++i) {
			int size = list.size();
			switch (size == 0 ? 0 : random.nextInt(6)) {
			case 0, 1 -> list.add(random.nextInt(size + 1), random.nextInt(100));
			case 2 -> list.set(random.nextInt(size), random.nextInt(100));
			case 3 -> list.remove(random.nextInt(size));
			case 4 -> list.move(random.nextInt(size), random.nextInt(size));
			default -> {
				if (random.nextInt(50) == 0) {
					list.clear();
				} else {
					list.add(random.nextInt(100));
				}
			}
			}
			if (random.nextInt(100) == 0) {
				pump.settle();
				assertThat(copy).isEqualTo(list);
			}
		}
		pump.settle();
		assertThat(copy).isEqualTo(list);
		assertThat(eachChangeCopy).isEqualTo(list);
	}

	@Test
	void aSlowCopyCatchesUpWithTheList() {
		ListBinding<Integer> numbers = Bindings.listOf(List.of());
		List<Integer> copy = new ArrayList<>();
		Collector<List<ListChange<Integer>>> slow = new Collector<>(1) {

			@Override
			public void onNext(List<ListChange<Integer>> batch) {
				batch.forEach(change -> change.applyTo(copy));
			}

		};
		numbers.subscribe(slow);

		Random random = new Random(7);
		for (int i = 0; i < 1000; ++i) {
			int size = numbers.get().size();
			if (size > 0 && random.nextBoolean()) {
				numbers.get().remove(random.nextInt(size));
			} else {
				numbers.get().add(random.nextInt(size + 1), i);
			}
			if (random.nextInt(20) == 0) {
				slow.subscription.request(1);
				assertThat(copy).isEqualTo(numbers.get());
			}
		}
		slow.subscription.request(1);
		assertThat(copy).isEqualTo(numbers.get());
	}

	@Test
	void aListPublishesEachChangeOnItsOwn() {
		// tag::list-each[]
		ReactiveList<String> chat = ReactiveList.create(); // <1>
		Collector<ListChange<String>> log = new Collector<>(Long.MAX_VALUE);
		chat.subscribe(log);

		chat.addAll(List.of("Hello", "How can I help?", "Bye"));
		chat.move(2, 0);

		assertThat(log.items).containsExactly(
				new Clear<>(), // <2>
				new Add<>(0, "Hello"),
				new Add<>(1, "How can I help?"),
				new Add<>(2, "Bye"),
				new Move<>(2, 0));
		// end::list-each[]
		assertThat(chat).containsExactly("Bye", "Hello", "How can I help?");
	}

	@Test
	void aValueComputedFromAListFollowsIt() {
		// tag::list-derived[]
		ListBinding<String> chat = Bindings.listOf(List.of("Hello"));
		ScalarBinding<Integer> count = Bindings.map(chat, List::size);

		Collector<Integer> badge = new Collector<>(Long.MAX_VALUE);
		count.subscribe(badge);
		chat.get().add("How can I help?");
		chat.get().set(1, "How may I help?"); // <1>

		assertThat(badge.items).containsExactly(1, 2);
		// end::list-derived[]
	}

	@Test
	void aMapBindingPublishesPutsAndRemovals() {
		// tag::map[]
		MapBinding<String, Integer> stock = Bindings.mapOf(Map.of("apples", 3));
		Collector<List<MapChange<String, Integer>>> view = new Collector<>(Long.MAX_VALUE);
		stock.subscribe(view);

		stock.get().put("pears", 5);
		stock.get().put("apples", 3); // <1>
		stock.get().remove("apples");
		stock.get().remove("plums");

		assertThat(view.items).containsExactly(
				List.of(new MapChange.Clear<>(), new MapChange.Put<>("apples", 3)),
				List.of(new MapChange.Put<>("pears", 5)),
				List.of(new MapChange.Remove<>("apples")));
		// end::map[]
	}

	@Test
	void changesMadeThroughTheViewsOfAMapArePublished() {
		MapBinding<String, Integer> stock = Bindings.mapOf(Map.of("apples", 3, "pears", 5, "plums", 0));
		Map<String, Integer> copy = new HashMap<>();
		stock.subscribe(each(batch -> batch.forEach(change -> change.applyTo(copy))));

		stock.get().values().removeIf(count -> count == 0);
		stock.get().entrySet().forEach(entry -> entry.setValue(entry.getValue() * 10));
		stock.get().keySet().remove("apples");
		stock.get().merge("pears", 1, Integer::sum);

		assertThat(stock.get()).containsExactlyEntriesOf(Map.of("pears", 51));
		assertThat(copy).isEqualTo(stock.get());
	}

	@Test
	void nullsAreRefused() {
		ReactiveList<String> list = ReactiveList.create();
		assertThatThrownBy(() -> list.add(null)).isInstanceOf(NullPointerException.class);
		assertThatThrownBy(() -> Bindings.listOf(java.util.Arrays.asList("a", null))).isInstanceOf(NullPointerException.class);
		ReactiveMap<String, String> map = ReactiveMap.create();
		assertThatThrownBy(() -> map.put("a", null)).isInstanceOf(NullPointerException.class);
		assertThatThrownBy(() -> map.put(null, "a")).isInstanceOf(NullPointerException.class);
		assertThat(list).isEmpty();
		assertThat(map).isEmpty();
	}

	@Test
	void closingAListBindingLeavesTheListAsItIs() {
		ListBinding<String> chat = Bindings.listOf(List.of("Hello"));
		Collector<List<ListChange<String>>> view = new Collector<>(Long.MAX_VALUE);
		chat.subscribe(view);
		Collector<ListChange<String>> log = new Collector<>(Long.MAX_VALUE);
		chat.get().subscribe(log);

		chat.close();
		chat.get().add("Bye");

		assertThat(view.completed).isTrue();
		assertThat(view.items).hasSize(1);
		assertThat(chat.get()).containsExactly("Hello", "Bye");
		assertThat(log.completed).isFalse();
		assertThat(log.items).endsWith(new Add<>(1, "Bye"));
	}

}
