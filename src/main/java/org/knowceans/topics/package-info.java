/**
 * Topic models: the hand-written LDA and HDP ("infinite LDA") samplers and
 * the samplers of the Gibbs meta-sampler, in subpackages by origin:
 *
 * <table>
 * <caption>subpackages</caption>
 * <tr><th>package</th><th>content</th><th>how it was created</th></tr>
 * <tr><td>{@code lda2005}</td><td>{@code LdaGibbsSampler}, the original
 * single-class LDA sampler</td><td>hand-written, 2005 (arbylon.net)</td></tr>
 * <tr><td>{@code simple}</td><td>{@code LdaGibbs}, {@code IldaGibbs} v0.95,
 * interfaces, topic display</td><td>hand-written, knowceans-ilda 0.96
 * (2011)</td></tr>
 * <tr><td>{@code paper}</td><td>{@code IldaGibbs} v0.9</td><td>the listing of
 * the appendix of TN2011/1 ({@code papers/ilda-2011})</td></tr>
 * <tr><td>{@code cgen2011}</td><td>PAM5, HPAM1, HPAM2 samplers in serial,
 * parallel and independent variants</td><td>generated in 2011 by the
 * original meta-sampler (published on arbylon.net), defects fixed in
 * 2026</td></tr>
 * <tr><td>{@code cgen}</td><td>samplers of all supported models in {@code
 * models/}</td><td>generated in 2026 by {@code org.knowceans.mixnet}
 * (source set {@code src/generated})</td></tr>
 * </table>
 *
 * <p>
 * {@link org.knowceans.topics.TopicRun} (2026) is the command-line runner of
 * the hand-written samplers ({@code java -jar dist/lda-simple.jar --help}).
 */
package org.knowceans.topics;
