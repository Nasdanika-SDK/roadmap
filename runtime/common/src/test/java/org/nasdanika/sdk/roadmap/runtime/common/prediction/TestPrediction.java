package org.nasdanika.sdk.roadmap.runtime.common.prediction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.Flow;
import java.util.concurrent.SubmissionPublisher;

import org.junit.jupiter.api.Test;
import org.nasdanika.sdk.roadmap.runtime.common.prediction.LinearLearner.Sample;
import org.nasdanika.sdk.runtime.common.waypoint.StateWaypoint;
import org.nasdanika.sdk.runtime.common.waypoint.Waypoints;

/**
 * A household's utility bill, which depends on the weather: a fixed charge, a cost for each heating
 * degree day and a cost for each cooling degree day. The costs are planted, so the answer is known.
 */
class TestPrediction {

	static final double FIXED = 40;
	static final double PER_HEATING_DEGREE_DAY = 0.12;
	static final double PER_COOLING_DEGREE_DAY = 0.20;

	/**
	 * The weather of a month and the bill for it.
	 */
	record Month(String period, double heating, double cooling, double bill) {

		Sample sample() {
			return new Sample(new double[] { heating, cooling }, bill);
		}

	}

	/**
	 * Ten years of months, from 2017. The mean temperature follows the seasons, and each year and
	 * each month is colder or warmer than normal by chance. A heating degree day is a degree of a
	 * day's mean temperature below 65 degrees Fahrenheit, and a cooling degree day a degree above it.
	 */
	static List<Month> household() {
		Random random = new Random(2026);
		List<Month> months = new ArrayList<>();
		for (int year = 2017; year < 2027; ++year) {
			double yearAnomaly = 4 * random.nextGaussian();
			for (int month = 0; month < 12; ++month) {
				double mean = 55 - 25 * Math.cos(2 * Math.PI * month / 12) + yearAnomaly + 3 * random.nextGaussian();
				double heating = 30 * Math.max(0, 65 - mean);
				double cooling = 30 * Math.max(0, mean - 65);
				double bill = FIXED
						+ PER_HEATING_DEGREE_DAY * heating
						+ PER_COOLING_DEGREE_DAY * cooling
						+ 4 * random.nextGaussian();
				months.add(new Month("%d-%02d".formatted(year, month + 1), heating, cooling, bill));
			}
		}
		return months;
	}

	@Test
	void publishesWhenReadyAndThenEverySoOften() {
		List<Month> months = household();
		LinearLearner learner = new LinearLearner(2, 60, 12, 6);
		try (SubmissionPublisher<Sample> bills = new SubmissionPublisher<>(Runnable::run, Flow.defaultBufferSize())) {
			bills.subscribe(learner);

			months.subList(0, 11).forEach(month -> bills.submit(month.sample()));
			assertThat(learner.getPredictor().get()).as("fewer samples than the minimum").isEmpty();

			bills.submit(months.get(11).sample());
			assertThat(learner.getPredictor().get()).hasValueSatisfying(predictor -> {
				assertThat(predictor.version()).isEqualTo(1);
				assertThat(predictor.sampleCount()).isEqualTo(12);
			});

			months.subList(12, 17).forEach(month -> bills.submit(month.sample()));
			assertThat(learner.getPredictor().get().orElseThrow().version()).as("not on every sample").isEqualTo(1);

			bills.submit(months.get(17).sample());
			assertThat(learner.getPredictor().get().orElseThrow().version()).isEqualTo(2);

			months.subList(18, months.size()).forEach(month -> bills.submit(month.sample()));
			assertThat(learner.getPredictor().get()).hasValueSatisfying(predictor -> {
				assertThat(predictor.version()).isEqualTo(1 + (120 - 12) / 6);
				assertThat(predictor.sampleCount()).as("the window").isEqualTo(60);
			});
		}
		assertThat(learner.getPredictor().isClosed()).isTrue();
		assertThat(learner.getPredictor().get()).as("the last predictor can still be served").isPresent();
	}

	@Test
	void recoversThePlantedCosts() {
		LinearLearner learner = new LinearLearner(2, 60, 12, 6);
		household().forEach(month -> learner.accept(month.sample()));
		double[] coefficients = learner.getPredictor().get().orElseThrow().coefficients();
		assertThat(coefficients[0]).isCloseTo(FIXED, within(5.0));
		assertThat(coefficients[1]).isCloseTo(PER_HEATING_DEGREE_DAY, within(0.01));
		assertThat(coefficients[2]).isCloseTo(PER_COOLING_DEGREE_DAY, within(0.02));
	}

	@Test
	void aForecastOutsideTheRangeSaysSo() {
		LinearLearner learner = new LinearLearner(2, 60, 12, 6);
		household().forEach(month -> learner.accept(month.sample()));
		LinearPredictor predictor = learner.getPredictor().get().orElseThrow();

		double[] coldest = { predictor.high()[0], 0 };
		double[] colder = { predictor.high()[0] + 300, 0 };
		assertThat(predictor.covers(coldest)).isTrue();
		assertThat(predictor.covers(colder)).as("a January colder than any in the window").isFalse();
		assertThat(predictor.predict(colder)).as("it still answers").isCompletedWithValueMatching(
				value -> value > predictor.apply(coldest));
	}

	record Predicted(String period, LinearPredictor predictor, double value, boolean covered) {
	}

	record Billed(String period, double amount) {
	}

	record Evaluated(String period, double residual) {
	}

	@Test
	void anEvaluationJoinsAPredictionAndTheBill() {
		List<Month> months = household();
		LinearLearner learner = new LinearLearner(2, 60, 12, 6);
		months.subList(0, 108).forEach(month -> learner.accept(month.sample())); // Up to 2025
		Month january = months.get(108);

		// tag::evaluation[]
		LinearPredictor served = learner.getPredictor().get().orElseThrow(); // <1>
		double[] forecast = { january.heating() * 1.1, january.cooling() }; // <2>
		StateWaypoint<String, double[]> observed = Waypoints.root("forecast", forecast);
		double value = served.predict(forecast).toCompletableFuture().join(); // <3>
		StateWaypoint<String, Predicted> predicted = observed.commit("predicted",
				new Predicted(january.period(), served, value, served.covers(forecast)));

		StateWaypoint<String, Billed> billed = Waypoints.root("billed", // <4>
				new Billed(january.period(), january.bill()));

		Predicted prediction = predicted.getState();
		Billed bill = billed.getState();
		assertThat(bill.period()).isEqualTo(prediction.period()); // <5>
		StateWaypoint<String, Evaluated> evaluated = predicted.merge("evaluated", // <6>
				new Evaluated(bill.period(), bill.amount() - prediction.value()),
				List.of(billed));
		// end::evaluation[]

		List<Object> parents = List.copyOf(evaluated.getParents());
		assertThat(parents).containsExactly(predicted, billed);
		assertThat(billed.getParents()).as("forecasting a bill does not cause it").isEmpty();
		assertThat(evaluated.lineage()).contains(observed);

		// The forecast was ten percent too cold. Predicting again from the weather that came splits
		// the residual into what the forecast missed and what the predictor missed.
		double fromWeather = served.apply(new double[] { january.heating(), january.cooling() });
		double forecastMissed = fromWeather - prediction.value();
		double predictorMissed = bill.amount() - fromWeather;
		assertThat(forecastMissed + predictorMissed).isCloseTo(evaluated.getState().residual(), within(1e-9));
		assertThat(forecastMissed).isCloseTo(-PER_HEATING_DEGREE_DAY * 0.1 * january.heating(), within(1.0));
		assertThat(predictorMissed).isCloseTo(0, within(12.0));
	}

}
