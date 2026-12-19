/**
 * Candidates for the runtime's {@code common} module. A package here keeps the name it would have
 * there, with {@code roadmap} added: {@code org.nasdanika.sdk.roadmap.runtime.common.prediction}
 * would graduate to {@code org.nasdanika.sdk.runtime.common.prediction}.
 */
module org.nasdanika.sdk.roadmap.runtime.common {

	requires transitive org.nasdanika.sdk.runtime.common;

	exports org.nasdanika.sdk.roadmap.runtime.common.prediction;

}
