/**
 * The Gibbs meta-sampler, re-created in 2026: generates the Gibbs sampler of a
 * mixture network (network of mixed membership, NoMM, in the thesis) from a
 * model script ({@code .mxn}),
 * following Heinrich (2012), <i>A generic approach to topic models and its
 * application to virtual communities</i>, Ch. 4–6 and App. C.
 *
 * <p>
 * The pipeline is a chain of pure functions over immutable values:
 * {@code ScriptParser} ({@link org.knowceans.mixnet.spec}) → {@code Analyzer}
 * ({@link org.knowceans.mixnet.model}) → {@code SamplerGenerator} ({@link
 * org.knowceans.mixnet.gen}) → {@code JavaRenderer} ({@link
 * org.knowceans.mixnet.ir}). {@link org.knowceans.mixnet.MixNetKernelGenerator}
 * is the command-line front end; {@link org.knowceans.mixnet.eval} checks the
 * results against reference samplers.
 *
 * <p>
 * <b>Origin.</b> Written in 2026 from the thesis; the 2011 generator was never
 * published, only its output ({@link org.knowceans.topics.cgen2011}). See
 * {@code docs/IDEA.md} and {@code docs/MODELS.md}.
 */
package org.knowceans.mixnet;
