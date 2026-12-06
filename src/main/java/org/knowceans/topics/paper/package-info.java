/**
 * The HDP ("infinite LDA") Gibbs sampler {@link
 * org.knowceans.topics.paper.IldaGibbs} v0.9 exactly as listed in the
 * appendix of the technical note TN2011/1, "Infinite LDA" – implementing the
 * HDP with minimum code complexity ({@code papers/ilda-2011}).
 *
 * <p>
 * <b>Origin.</b> Hand-written by Gregor Heinrich, 2011; transcribed from the
 * paper's listing and kept verbatim apart from the package declaration.
 *
 * <p>
 * <b>Known defects (2026, not fixed here).</b> The listing shares the defects
 * fixed in {@link org.knowceans.topics.simple.IldaGibbs} 0.96 (see the
 * {@code 2026 fix} comments there): the new-topic mass at {@code tau[K]}
 * collides with topic ids once gaps exist; {@code initq} builds phi by topic
 * id while {@code runq} and {@code ppx} read it by position; {@code run}
 * restarts {@code iter} per call. In addition, the Escobar–West odds read
 * {@code 1. / (1. - ...)} with {@code gamma} where 0.96 has
 * {@code 1. / (1. + ...)} with {@code agamma}, so the Bernoulli probability
 * is not in [0, 1], and the estimation of beta is commented out. The Antoniak
 * table sampler it calls ({@code Samplers.randAntoniak}) is fixed in the
 * library, so the listing now draws correct table counts.
 */
package org.knowceans.topics.paper;
