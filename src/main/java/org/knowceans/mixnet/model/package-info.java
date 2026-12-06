/**
 * Semantics of a mixture network (NoMM in Heinrich 2012): {@link org.knowceans.mixnet.model.Analyzer} resolves a
 * script into a {@link org.knowceans.mixnet.model.MixNet} (node instances,
 * edges, sequences, dependency groups) and classifies its structures after the
 * typology of Heinrich (2012), Ch. 5; structures the generator cannot handle
 * yet are rejected with their code ({@link
 * org.knowceans.mixnet.model.UnsupportedStructureException}). Written in 2026.
 */
package org.knowceans.mixnet.model;
