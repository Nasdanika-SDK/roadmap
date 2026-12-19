package org.nasdanika.sdk.roadmap.runtime.common.prediction;

import java.util.concurrent.CompletionStage;

/**
 * A function from features to a prediction, which answers later. A regression answers at once, a
 * language model in seconds, and both have this one method.
 *
 * <p>
 * A predictor is a value. A learner publishes a new predictor when it has learned more, and never
 * changes one it has published, so a prediction can say which predictor made it. What a predictor
 * carries besides the function depends on its kind: coefficients and the range it was fitted on
 * for a regression, a model, its options, a prompt and a set of examples for a language model.
 * So it is not part of this interface.
 *
 * <p>
 * A predictor has no side effects, so that a retry or a replay is safe. A single call to a
 * language model is a predictor. An agent that calls tools is not.
 *
 * <p>
 * A stream of predictions is not the predictor's work. An operator that takes requests and the
 * latest predictor, and publishes predictions, does it.
 *
 * @param <F> The type of the features
 * @param <L> The type of the prediction, a label in the words of machine learning
 */
// tag::predictor[]
@FunctionalInterface
public interface Predictor<F, L> {

	/**
	 * @return One prediction, completed when it is ready, or completed exceptionally if the
	 * features cannot be used
	 */
	CompletionStage<L> predict(F features);

}
// end::predictor[]
