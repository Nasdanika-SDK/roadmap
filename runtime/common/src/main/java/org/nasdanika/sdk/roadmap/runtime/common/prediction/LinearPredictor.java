package org.nasdanika.sdk.roadmap.runtime.common.prediction;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;

/**
 * A linear model as {@link LinearLearner} publishes it: an intercept and a coefficient for each
 * feature, with what it was fitted on. Equality is identity: two fits with the same coefficients
 * are still two predictors, as two waypoints at the same element are two waypoints.
 *
 * @param version Which of a learner's predictors this is, counted from 1
 * @param sampleCount How many samples it was fitted to
 * @param coefficients The intercept, then one coefficient for each feature
 * @param low The lowest value of each feature among those samples
 * @param high The highest value of each feature among those samples
 */
public record LinearPredictor(long version, int sampleCount, double[] coefficients, double[] low, double[] high)
		implements Predictor<double[], Double> {

	public LinearPredictor {
		if (low.length != coefficients.length - 1 || high.length != low.length) {
			throw new IllegalArgumentException("Expected an intercept and a range for each feature");
		}
		coefficients = coefficients.clone();
		low = low.clone();
		high = high.clone();
	}

	public int featureCount() {
		return low.length;
	}

	@Override
	public CompletionStage<Double> predict(double[] features) {
		if (features.length != featureCount()) {
			return CompletableFuture.failedFuture(new IllegalArgumentException(
					"Expected " + featureCount() + " features, got " + features.length));
		}
		return CompletableFuture.completedFuture(apply(features));
	}

	/**
	 * The prediction, computed at once, as {@link #predict(double[])} completes with it.
	 */
	public double apply(double[] features) {
		double value = coefficients[0];
		for (int i = 0; i < features.length; ++i) {
			value += coefficients[i + 1] * features[i];
		}
		return value;
	}

	/**
	 * @return true if every feature is within the range this predictor was fitted on. A linear model
	 * answers outside its range too, and the answer may be far off, so a forecast that uses it there
	 * should say so.
	 */
	public boolean covers(double[] features) {
		for (int i = 0; i < features.length; ++i) {
			if (features[i] < low[i] || features[i] > high[i]) {
				return false;
			}
		}
		return true;
	}

	@Override
	public double[] coefficients() {
		return coefficients.clone();
	}

	@Override
	public double[] low() {
		return low.clone();
	}

	@Override
	public double[] high() {
		return high.clone();
	}

	@Override
	public boolean equals(Object obj) {
		return this == obj;
	}

	@Override
	public int hashCode() {
		return System.identityHashCode(this);
	}

}
