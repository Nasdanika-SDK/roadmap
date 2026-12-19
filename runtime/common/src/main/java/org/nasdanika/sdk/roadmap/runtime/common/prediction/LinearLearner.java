package org.nasdanika.sdk.roadmap.runtime.common.prediction;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;
import java.util.Optional;
import java.util.concurrent.Flow;

import org.nasdanika.sdk.runtime.common.flow.Bindings;
import org.nasdanika.sdk.runtime.common.flow.ScalarBinding;
import org.nasdanika.sdk.runtime.common.flow.ValueBinding;

/**
 * Ordinary least squares on a window of the latest samples: a subscriber of samples that publishes
 * {@link LinearPredictor}s to a binding.
 *
 * <h2>Ready is not good</h2>
 *
 * A fit of p features and an intercept needs at least p + 1 samples, and then it is unique only if
 * the features vary independently enough. That makes the learner able to publish, and says nothing
 * of whether what it publishes is any good. So the learner waits for a minimum that the caller sets,
 * at least p + 1, and a window in which the features are not independent publishes nothing. Whether
 * a predictor is good is for an evaluation to say, after the fact.
 *
 * <h2>Publishing</h2>
 *
 * The learner publishes when it first has the minimum, and then every so many samples, not on every
 * one. The binding holds the latest predictor, which is what an inference reads when it fires: a
 * predictor is served by being the binding's value, and a request uses the predictor that is the
 * value when it is served.
 *
 * <h2>As an operator</h2>
 *
 * In the terms of the runtime's {@code Operator}, the window is an input port whose lower bound is
 * the minimum and whose upper bound is the size of the window, and the predictors are an output
 * port. This sketch is a subscriber and a binding, because the runtime has the contract of an
 * operator and no base implementation of it yet.
 *
 * <p>
 * The normal equations are solved by elimination, which is enough for a few features of moderate
 * scale. Not thread safe: a publisher calls a subscriber one item at a time.
 */
public class LinearLearner implements Flow.Subscriber<LinearLearner.Sample> {

	/**
	 * Features and the label observed with them.
	 */
	public record Sample(double[] features, double label) {

		public Sample {
			features = features.clone();
		}

		@Override
		public double[] features() {
			return features.clone();
		}

	}

	private final int featureCount;
	private final int window;
	private final int minimum;
	private final int refitEvery;

	private final Deque<Sample> samples = new ArrayDeque<>();
	private final ValueBinding<Optional<LinearPredictor>> predictor = Bindings.value(Optional.empty());
	private long version;
	private int sinceFit;

	/**
	 * @param featureCount How many features a sample has
	 * @param window How many of the latest samples a fit uses
	 * @param minimum How many samples the first fit waits for, at least {@code featureCount + 1}
	 * @param refitEvery How many new samples after a fit the next fit waits for
	 */
	public LinearLearner(int featureCount, int window, int minimum, int refitEvery) {
		if (minimum < featureCount + 1) {
			throw new IllegalArgumentException("A fit of " + featureCount
					+ " features and an intercept needs at least " + (featureCount + 1) + " samples");
		}
		if (window < minimum) {
			throw new IllegalArgumentException("The window must hold at least the minimum");
		}
		if (refitEvery < 1) {
			throw new IllegalArgumentException("Refit every 1 sample or more");
		}
		this.featureCount = featureCount;
		this.window = window;
		this.minimum = minimum;
		this.refitEvery = refitEvery;
	}

	/**
	 * @return The latest predictor, empty until the learner has fitted one
	 */
	public ScalarBinding<Optional<LinearPredictor>> getPredictor() {
		return predictor;
	}

	/**
	 * Takes a sample, and publishes a predictor if it is time to.
	 */
	public void accept(Sample sample) {
		if (sample.features.length != featureCount) {
			throw new IllegalArgumentException("Expected " + featureCount + " features, got " + sample.features.length);
		}
		samples.addLast(sample);
		if (samples.size() > window) {
			samples.removeFirst();
		}
		++sinceFit;
		if (samples.size() >= minimum && (version == 0 || sinceFit >= refitEvery)) {
			fit();
		}
	}

	private void fit() {
		int columns = featureCount + 1;
		double[][] xtx = new double[columns][columns];
		double[] xty = new double[columns];
		double[] low = new double[featureCount];
		double[] high = new double[featureCount];
		Arrays.fill(low, Double.POSITIVE_INFINITY);
		Arrays.fill(high, Double.NEGATIVE_INFINITY);
		double[] row = new double[columns];
		row[0] = 1;
		for (Sample sample: samples) {
			for (int i = 0; i < featureCount; ++i) {
				double feature = sample.features[i];
				row[i + 1] = feature;
				low[i] = Math.min(low[i], feature);
				high[i] = Math.max(high[i], feature);
			}
			for (int i = 0; i < columns; ++i) {
				xty[i] += row[i] * sample.label;
				for (int j = 0; j < columns; ++j) {
					xtx[i][j] += row[i] * row[j];
				}
			}
		}
		solve(xtx, xty).ifPresent(coefficients -> {
			predictor.set(Optional.of(new LinearPredictor(++version, samples.size(), coefficients, low, high)));
			sinceFit = 0;
		});
	}

	/**
	 * Gaussian elimination with partial pivoting, in place.
	 *
	 * @return The solution, or empty if the matrix is singular: in this window the features do not
	 * vary independently enough to fit
	 */
	static Optional<double[]> solve(double[][] a, double[] b) {
		int n = b.length;
		double scale = 0;
		for (double[] row: a) {
			for (double value: row) {
				scale = Math.max(scale, Math.abs(value));
			}
		}
		for (int column = 0; column < n; ++column) {
			int pivot = column;
			for (int r = column + 1; r < n; ++r) {
				if (Math.abs(a[r][column]) > Math.abs(a[pivot][column])) {
					pivot = r;
				}
			}
			if (Math.abs(a[pivot][column]) <= 1e-12 * scale) {
				return Optional.empty();
			}
			double[] rowSwap = a[column];
			a[column] = a[pivot];
			a[pivot] = rowSwap;
			double bSwap = b[column];
			b[column] = b[pivot];
			b[pivot] = bSwap;
			for (int r = column + 1; r < n; ++r) {
				double factor = a[r][column] / a[column][column];
				b[r] -= factor * b[column];
				for (int c = column; c < n; ++c) {
					a[r][c] -= factor * a[column][c];
				}
			}
		}
		double[] x = new double[n];
		for (int r = n - 1; r >= 0; --r) {
			double sum = b[r];
			for (int c = r + 1; c < n; ++c) {
				sum -= a[r][c] * x[c];
			}
			x[r] = sum / a[r][r];
		}
		return Optional.of(x);
	}

	@Override
	public void onSubscribe(Flow.Subscription subscription) {
		subscription.request(Long.MAX_VALUE);
	}

	@Override
	public void onNext(Sample item) {
		accept(item);
	}

	/**
	 * Ends the binding. Its value stays the last predictor, which can still be served.
	 */
	@Override
	public void onError(Throwable throwable) {
		predictor.close();
	}

	/**
	 * Ends the binding. Its value stays the last predictor, which can still be served.
	 */
	@Override
	public void onComplete() {
		predictor.close();
	}

}
