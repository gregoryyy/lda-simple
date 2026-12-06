/*
 * (C) 2026, lda-simple revival of the Gibbs meta-sampler (Heinrich 2009/2012). GPL v3.
 */
package org.knowceans.corpus;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

/**
 * Per-document side data of a corpus, such as the authors or labels of the
 * NIPS documents ({@code nips.authors}, {@code nips.labels}): one line per
 * document with space-separated integer values. Used by generated samplers for
 * observed nodes (N2) and for further token sequences.
 *
 * <p>
 * Added in 2026 for the regenerated samplers ({@code org.knowceans.topics.cgen});
 * not part of the 2011 knowceans-tools.
 */
public final class SideData {

    private SideData() {}

    /** reads one int array per line; a missing file is an error */
    public static int[][] read(String file) {
        try {
            List<String> lines = Files.readAllLines(Path.of(file));
            while (!lines.isEmpty() && lines.get(lines.size() - 1).isBlank()) lines.remove(lines.size() - 1);
            int[][] out = new int[lines.size()][];
            for (int i = 0; i < out.length; i++) {
                String l = lines.get(i).strip();
                out[i] = l.isEmpty() ? new int[0] : Arrays.stream(l.split("\\s+")).mapToInt(Integer::parseInt).toArray();
            }
            return out;
        } catch (IOException e) {
            throw new UncheckedIOException("side data " + file, e);
        }
    }

    /**
     * the rows of the given documents, e.g. of {@link NumCorpus#getOrigDocIds()}
     * after a split; empty rows are an error, since values are drawn from them
     */
    public static int[][] select(int[][] data, int[] docs) {
        int[][] out = new int[docs.length][];
        for (int i = 0; i < docs.length; i++) {
            out[i] = data[docs[i]];
            if (out[i].length == 0) throw new IllegalArgumentException("no side data values for document " + docs[i]);
        }
        return out;
    }

    /** range of the values: maximum + 1 */
    public static int range(int[][] data) {
        int max = -1;
        for (int[] row : data) for (int v : row) max = Math.max(max, v);
        return max + 1;
    }
}
