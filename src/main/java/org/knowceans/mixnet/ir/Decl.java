/*
 * (C) 2026, lda-simple revival of the Gibbs meta-sampler (Heinrich 2009/2012). GPL v3.
 */
package org.knowceans.mixnet.ir;

import java.util.List;

/** Declarations of the target-code AST: compilation unit, fields, methods. */
public sealed interface Decl {

    record Param(String type, String name) {}

    record Field(String comment, String modifiers, String type, String name, Expr init) implements Decl {}

    record Method(String doc, List<String> annotations, String modifiers, String returnType, String name,
        List<Param> params, List<Stmt> body) implements Decl {}

    /** verbatim member code (code@class injection) */
    record RawMember(String code) implements Decl {}

    /** a section comment between members */
    record Section(String title) implements Decl {}

    /** one Java compilation unit with a single top-level class */
    record Unit(String header, String pkg, List<String> imports, String doc, String name, String superclass,
        List<String> interfaces, List<Decl> members) {}
}
