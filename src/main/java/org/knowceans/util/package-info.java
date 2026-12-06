/**
 * Utilities of knowceans-tools (Gregor Heinrich, 2005–2011): random number
 * generation ({@link org.knowceans.util.CokusRandom}, a Mersenne twister),
 * samplers, special functions ({@link org.knowceans.util.Gamma}), Dirichlet
 * hyperparameter estimation ({@link org.knowceans.util.DirichletEstimation}),
 * vectors, a parallel loop ({@link org.knowceans.util.ParallelFor}) and a
 * stop watch.
 *
 * <p>
 * <b>Origin.</b> Copied in 2026 from the knowceans-tools sources the 2011
 * samplers were built against, unchanged. One class is new: {@link
 * org.knowceans.util.DirichletMap} (2026), the fixed-point hyperparameter
 * estimators (Heinrich 2012, Eqs. 6.7, 6.8) used by the regenerated samplers,
 * with optional damping.
 */
package org.knowceans.util;
