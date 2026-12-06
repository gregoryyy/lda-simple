/**
 * Corpus classes of knowceans-tools (Gregor Heinrich, 2005–2011): documents
 * in the knowceans "svmlight" format ({@code nterms term:freq ...}),
 * vocabularies, labels, authors and training/test splits ({@link
 * org.knowceans.corpus.NumCorpus}, {@link org.knowceans.corpus.LabelNumCorpus}),
 * and the synthetic "bars" corpus ({@link org.knowceans.corpus.VisCorpus}).
 *
 * <p>
 * <b>Origin.</b> Copied in 2026 from the knowceans-tools sources that the
 * 2011 samplers were built against, unchanged, because that library has no
 * Maven coordinate. One class is new: {@link org.knowceans.corpus.SideData}
 * (2026) reads per-document side data such as authors and labels for the
 * generated samplers.
 */
package org.knowceans.corpus;
