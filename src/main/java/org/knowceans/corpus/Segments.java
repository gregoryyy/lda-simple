/*
 * (C) 2026, lda-simple revival of the Gibbs meta-sampler (Heinrich 2009/2012). GPL v3.
 */
package org.knowceans.corpus;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * Words of a corpus grouped into segments, for models with sub-sequences
 * (E1S, Heinrich 2012, Sec. 5.3.1), such as latent Dirichlet co-clustering:
 * {@code w[m][s][n]} is word n of segment s of document m.
 *
 * <p>
 * Segments are the paragraphs of a document if the corpus file has them (the
 * paragraph format of {@link NumCorpus#read(String)}, which repeats
 * {@code nterms (term:freq)*} per paragraph on the document's line).
 * Otherwise, if a segment length is given, the words of a document are cut
 * into segments of that many words; the last segment takes the remainder.
 * Words are shuffled within their segment, as {@link NumCorpus#getDocWords}
 * does within documents.
 *
 * <p>
 * Added in 2026 for the regenerated samplers ({@code org.knowceans.topics.cgen});
 * not part of the 2011 knowceans-tools.
 */
public final class Segments {

    private Segments() {}

    /**
     * @param corpus the corpus (a split keeps the paragraphs of its documents)
     * @param rand random number generator for shuffling, or null
     * @param length segment length in words for documents without paragraphs; 0: a document without
     *        paragraphs is one segment
     * @return words per segment per document
     */
    public static int[][][] of(NumCorpus corpus, Random rand, int length) {
        int[][][] out = new int[corpus.getNumDocs()][][];
        for (int m = 0; m < out.length; m++) out[m] = of(corpus.getDoc(m), rand, length);
        return out;
    }

    static int[][] of(Document d, Random rand, int length) {
        int[] bounds = d.getParBounds();
        List<List<Integer>> segs = new ArrayList<>();
        if (bounds != null && bounds.length > 1) {
            int start = 0;
            for (int end : bounds) {
                segs.add(words(d, start, end));
                start = end;
            }
        } else {
            List<Integer> all = words(d, 0, d.getNumTerms());
            if (rand != null) Collections.shuffle(all, rand);
            if (length <= 0 || all.size() <= length) segs.add(all);
            else
                for (int i = 0; i < all.size(); i += length) segs.add(all.subList(i, Math.min(all.size(), i + length)));
        }
        int[][] out = new int[segs.size()][];
        for (int s = 0; s < out.length; s++) {
            List<Integer> seg = new ArrayList<>(segs.get(s));
            if (rand != null) Collections.shuffle(seg, rand);
            out[s] = seg.stream().mapToInt(Integer::intValue).toArray();
        }
        return out;
    }

    /** the words of terms [start, end) of a document, in term order */
    static List<Integer> words(Document d, int start, int end) {
        List<Integer> w = new ArrayList<>();
        for (int i = start; i < end; i++)
            for (int j = 0; j < d.getCount(i); j++) w.add(d.getTerm(i));
        return w;
    }
}
