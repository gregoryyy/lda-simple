/*
 * (C) 2026, lda-simple revival of the Gibbs meta-sampler (Heinrich 2009/2012). GPL v3.
 */
package org.knowceans.mixnet.gen;

import java.util.LinkedHashMap;
import java.util.Map;

import org.knowceans.mixnet.ir.Expr;

/**
 * Call context of a facet (Heinrich 2012, App. C.2.1, "function
 * contextualisation"): the facet result depends on where it is called from.
 * Here this is explicit and immutable: the phase (training or query data),
 * the location (method being generated) and the values bound to edges, e.g.
 * candidate values {@code hx} inside the weight loop instead of the token
 * value {@code x[m][n]}.
 */
public record Ctx(Phase phase, Location location, Map<String, Expr> bound, boolean parallel) {

    public enum Phase { TRAIN, QUERY }

    public enum Location { CONSTRUCTOR, INIT, KERNEL, ALPHA, PPX, CHECK }

    public static Ctx of(Phase p, Location l, boolean parallel) {
        return new Ctx(p, l, Map.of(), parallel);
    }

    /** a copy with an additional binding edge -> value */
    public Ctx bind(String edge, Expr value) {
        Map<String, Expr> b = new LinkedHashMap<>(bound);
        b.put(edge, value);
        return new Ctx(phase, location, Map.copyOf(b), parallel);
    }

    public Ctx at(Location l) {
        return new Ctx(phase, l, bound, parallel);
    }

    public boolean query() {
        return phase == Phase.QUERY;
    }
}
