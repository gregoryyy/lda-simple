/*
 * (C) 2026, lda-simple revival of the Gibbs meta-sampler (Heinrich 2009/2012). GPL v3.
 */
package org.knowceans.mixnet.model;

/**
 * A well-formed mixture-network script whose structure the meta-sampler cannot generate
 * yet. {@link #structure()} is the code of the mixture-network typology (Heinrich 2012,
 * Ch. 5), e.g. N2 for observed parameters. See docs/TODO.md.
 */
public final class UnsupportedStructureException extends IllegalArgumentException {

    private static final long serialVersionUID = 1L;

    private final String structure;

    public UnsupportedStructureException(String where, String structure, String what) {
        super(where + ": " + what + " (" + structure + ") is not supported yet, see docs/TODO.md");
        this.structure = structure;
    }

    /** typology code of the unsupported structure, e.g. N2, E2, C5 */
    public String structure() {
        return structure;
    }
}
