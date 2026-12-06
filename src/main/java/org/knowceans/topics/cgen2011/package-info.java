/**
 * Gibbs samplers for PAM5 and hierarchical PAM (HPAM1, HPAM2) generated in
 * 2011 by the original Gibbs meta-sampler (Heinrich 2009, 2012, Ch. 6 and
 * App. C) from the scripts {@code models/pam.mxn}, {@code models/hpam.mxn} and
 * {@code models/hpam2.mxn}. Class name suffixes: {@code i} independent
 * samplers (one Gibbs step per hidden edge), {@code p} parallel kernel.
 *
 * <p>
 * <b>Origin.</b> Generated code as published on arbylon.net in 2011; the
 * generator itself was never published. Imported verbatim (git history), then
 * corrected in 2026; every correction is marked {@code 2026 fix}: the
 * iteration counter shadowed in {@code run()} (so {@code estAlpha} never ran),
 * the size of the k-to-j maps and the hyperparameter sums in {@code
 * estAlpha}, and HPAM1's {@code gammasum} computed before the constant
 * {@code L}. The defects show that this published code is not the final code
 * of the thesis experiments (which report estimated hyperparameters); that
 * code is in the author's backups and is to be compared later. The serial
 * samplers are the references of the bitwise
 * equivalence test of the regenerated samplers ({@code
 * org.knowceans.mixnet.eval.Compare}).
 */
package org.knowceans.topics.cgen2011;
