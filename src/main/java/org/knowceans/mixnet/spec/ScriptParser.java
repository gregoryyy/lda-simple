/*
 * (C) 2026, lda-simple revival of the Gibbs meta-sampler (Heinrich 2009/2012). GPL v3.
 */
package org.knowceans.mixnet.spec;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.knowceans.mixnet.spec.Script.Dim;
import org.knowceans.mixnet.spec.Script.EdgeDecl;
import org.knowceans.mixnet.spec.Script.NetLine;
import org.knowceans.mixnet.spec.Script.NodeDecl;
import org.knowceans.mixnet.spec.Script.SeqDecl;
import org.knowceans.mixnet.spec.Script.Selector;

/**
 * Parser for mixture-network scripts following the grammar of Heinrich (2012), Fig. C.2,
 * with the sections mixnet, description, preferences, import, nodes,
 * sequences, edges, network and code@location. The grammar is line-based,
 * so the parser is a section state machine with one production per line.
 */
public final class ScriptParser {

    private static final Pattern SECTION = Pattern.compile(
        "^(description|preferences|import|nodes|sequences|edges|network|code@[\\w:]+)\\s*:\\s*$");
    private static final Pattern NAME = Pattern.compile("^\\s*mixnet\\s*=\\s*(\\S+)\\s*$");
    private static final Pattern LABELLED = Pattern.compile("^(?:([\\w\\-.]+)\\s*=\\s*)?(\\w+)\\s*:(.*)$");
    private static final Pattern SEQ_LABEL = Pattern.compile("^(?:([\\w\\-.]+)\\s*=\\s*)?(\\w+)\\s*::\\s*$");
    private static final Pattern PARAM = Pattern.compile("^(\\w+)\\s*(?:\\[([^\\]]*)\\])?$");
    private static final Pattern COUPLE = Pattern.compile("^(?:([\\w\\-.]+)\\s*=\\s*)?(\\w+)(\\s*==\\s*\\w+)+$");
    private static final Pattern SELECTOR_START = Pattern.compile("^(\\w+)\\s*:\\s*\\{(.*)$");

    private ScriptParser() {}

    /** parse a file, resolving import sections relative to it */
    public static Script parse(Path file) throws IOException {
        Script s = parse(Files.readString(file), file.toString());
        Script merged = null;
        for (String imp : s.imports()) {
            Script base = parse(file.resolveSibling(imp));
            merged = merged == null ? base : merge(merged, base);
        }
        return merged == null ? s : merge(merged, s);
    }

    public static Script parse(String text, String source) {
        String name = null;
        StringBuilder desc = new StringBuilder();
        Map<String, String> prefs = new LinkedHashMap<>();
        List<NodeDecl> nodes = new ArrayList<>();
        List<String> couplings = new ArrayList<>();
        List<SeqDecl> seqs = new ArrayList<>();
        List<EdgeDecl> edges = new ArrayList<>();
        List<NetLine> net = new ArrayList<>();
        Map<String, Selector> selectors = new LinkedHashMap<>();
        Map<String, StringBuilder> code = new LinkedHashMap<>();
        List<String> imports = new ArrayList<>();

        String section = null;
        String edgeSeq = null;
        Selector open = null;
        StringBuilder selCode = null;
        String[] lines = text.split("\r?\n", -1);
        for (int ln = 0; ln < lines.length; ln++) {
            String raw = lines[ln];
            int lineNo = ln + 1;
            // selector blocks and code sections keep their text verbatim
            if (open != null) {
                String t = raw.strip();
                if (t.equals("}.") || t.endsWith("}.")) {
                    selCode.append(t, 0, t.length() - 2);
                    selectors.put(open.var(), new Selector(open.var(), selCode.toString().stripTrailing(), open.line()));
                    open = null;
                } else {
                    selCode.append(raw).append("\n");
                }
                continue;
            }
            String line = stripComment(raw).strip();
            if (section != null && section.startsWith("code@")) {
                Matcher sm = SECTION.matcher(line);
                if (!sm.matches()) {
                    code.get(section.substring(5)).append(raw).append("\n");
                    continue;
                }
            }
            if (line.isEmpty()) continue;
            try {
                Matcher nm = NAME.matcher(line);
                if (name == null && nm.matches()) {
                    name = nm.group(1);
                    continue;
                }
                Matcher sm = SECTION.matcher(line);
                if (sm.matches()) {
                    section = sm.group(1);
                    if (section.startsWith("code@")) code.put(section.substring(5), new StringBuilder());
                    edgeSeq = null;
                    continue;
                }
                if (section == null) throw err(source, lineNo, "statement outside of a section: " + line);
                switch (section) {
                    case "description" -> desc.append(line).append("\n");
                    case "preferences" -> {
                        String[] kv = line.split("=", 2);
                        if (kv.length != 2) throw err(source, lineNo, "preference 'key = value' expected");
                        prefs.put(kv[0].strip(), kv[1].strip());
                    }
                    case "import" -> imports.add(line);
                    case "nodes" -> {
                        if (COUPLE.matcher(line).matches()) couplings.add(line);
                        else nodes.add(node(line, source, lineNo));
                    }
                    case "sequences" -> seqs.add(sequence(line, source, lineNo));
                    case "edges" -> {
                        Matcher m = SEQ_LABEL.matcher(line);
                        if (m.matches()) {
                            edgeSeq = m.group(2);
                            continue;
                        }
                        if (edgeSeq == null) throw err(source, lineNo, "edge outside of a 'seq ::' group");
                        Matcher e = LABELLED.matcher(line);
                        if (!e.matches()) throw err(source, lineNo, "edge 'label = x : X' expected");
                        edges.add(new EdgeDecl(edgeSeq, e.group(1), e.group(2), ExprParser.parse(e.group(3)), lineNo));
                    }
                    case "network" -> {
                        Matcher s = SELECTOR_START.matcher(line);
                        if (s.matches() && !line.contains(">>")) {
                            open = new Selector(s.group(1), null, lineNo);
                            selCode = new StringBuilder();
                            String rest = s.group(2).strip();
                            if (rest.endsWith("}.")) {
                                selectors.put(open.var(), new Selector(open.var(),
                                    rest.substring(0, rest.length() - 2).strip(), lineNo));
                                open = null;
                            } else if (!rest.isEmpty()) selCode.append(rest).append("\n");
                            continue;
                        }
                        net.add(netLine(line, source, lineNo));
                    }
                    default -> throw err(source, lineNo, "unknown section " + section);
                }
            } catch (IllegalArgumentException e) {
                if (e.getMessage() != null && e.getMessage().startsWith(source)) throw e;
                throw err(source, lineNo, e.getMessage());
            }
        }
        if (open != null) throw err(source, open.line(), "selector block '" + open.var() + "' not closed with '}.'");
        Map<String, String> codeMap = new LinkedHashMap<>();
        code.forEach((k, v) -> codeMap.put(k, v.toString()));
        return new Script(name, desc.toString().strip(), prefs, nodes, couplings, seqs, edges, net, selectors,
            codeMap, imports, source);
    }

    /** strip '#' comments (selector and code blocks are handled before) */
    static String stripComment(String line) {
        int i = line.indexOf('#');
        return i < 0 ? line : line.substring(0, i);
    }

    static NodeDecl node(String line, String src, int ln) {
        String[] parts = line.split("\\|", 2);
        Matcher m = LABELLED.matcher(parts[0].strip());
        if (!m.matches()) throw err(src, ln, "node 'label = theta : M, K | alpha : 1' expected");
        List<String> paramFields = splitTop(m.group(3), ':');
        List<Dim> dims = dims(paramFields.get(0));
        List<String> flags = new ArrayList<>();
        String hyper = null;
        List<Dim> hdims = List.of();
        if (parts.length > 1) {
            List<String> h = splitTop(parts[1], ':');
            hyper = h.get(0).strip();
            if (h.size() < 2) throw err(src, ln, "hyperparameter dimension expected: '" + hyper + " : 1'");
            hdims = dims(h.get(1));
            h.subList(2, h.size()).forEach(f -> flags.addAll(splitList(f)));
        } else {
            paramFields.subList(1, paramFields.size()).forEach(f -> flags.addAll(splitList(f)));
        }
        return new NodeDecl(m.group(1), m.group(2), dims, hyper, hdims, flags, ln);
    }

    static List<Dim> dims(String text) {
        return splitList(text).stream().map(d -> {
            int eq = d.indexOf('=');
            if (eq > 0) {
                String c = d.substring(0, eq).strip();
                long v = Long.parseLong(d.substring(eq + 1).strip());
                return new Dim(ExprParser.parse(c), c, v);
            }
            return Dim.of(ExprParser.parse(d));
        }).toList();
    }

    static SeqDecl sequence(String line, String src, int ln) {
        Matcher m = LABELLED.matcher(line);
        if (!m.matches()) throw err(src, ln, "sequence 'words = w : m, n : M, w[m].length : W' expected");
        List<String> f = splitTop(m.group(3), ':');
        if (f.size() != 3) throw err(src, ln, "sequence needs 'indices : ranges : total'");
        // sub-sequences (Fig. C.2): "m, n in s" -- n runs inside the sequence s
        String indices = f.get(0), nesting = null;
        Matcher nest = Pattern.compile("(.*?)\\s+((?:in|ni)\\s+\\w+)\\s*").matcher(indices);
        if (nest.matches()) {
            indices = nest.group(1);
            nesting = nest.group(2);
        }
        List<String> idx = splitList(indices);
        List<org.knowceans.mixnet.ir.Expr> ranges = splitList(f.get(1)).stream().map(ExprParser::parse).toList();
        if (idx.size() != ranges.size()) throw err(src, ln, "number of indices and ranges differ");
        return new SeqDecl(m.group(1), m.group(2), idx, ranges, f.get(2).strip(), nesting, ln);
    }

    static NetLine netLine(String line, String src, int ln) {
        String[] p = line.split(">>");
        if (p.length != 3) throw err(src, ln, "network line 'inputs >> param | hyper >> outputs' expected");
        List<String> in = splitList(p[0]);
        String[] nh = p[1].split("\\|");
        Matcher pm = PARAM.matcher(nh[0].strip());
        if (!pm.matches()) throw err(src, ln, "parameter 'theta' or 'theta[m,x]' expected");
        List<String> idx = pm.group(2) == null ? null : splitList(pm.group(2));
        String hyper = null;
        List<String> hidx = null;
        if (nh.length > 1) {
            Matcher hm = PARAM.matcher(nh[1].strip());
            if (!hm.matches()) throw err(src, ln, "hyperparameter 'alpha' or 'alpha[x]' expected");
            hyper = hm.group(1);
            hidx = hm.group(2) == null ? null : splitList(hm.group(2));
        }
        return new NetLine(in, pm.group(1), idx, hyper, hidx, splitList(p[2]), ln);
    }

    /** split at a separator outside of brackets */
    static List<String> splitTop(String s, char sep) {
        List<String> out = new ArrayList<>();
        int depth = 0, st = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '[' || c == '(') depth++;
            else if (c == ']' || c == ')') depth--;
            else if (c == sep && depth == 0) {
                out.add(s.substring(st, i).strip());
                st = i + 1;
            }
        }
        out.add(s.substring(st).strip());
        return out;
    }

    static List<String> splitList(String s) {
        if (s.isBlank()) return List.of();
        return splitTop(s, ',').stream().map(String::strip).filter(x -> !x.isEmpty()).toList();
    }

    static IllegalArgumentException err(String src, int line, String msg) {
        return new IllegalArgumentException(src + ":" + line + ": " + msg);
    }

    /** merge base (imported) and override: override wins on equal keys */
    static Script merge(Script base, Script over) {
        Map<String, String> prefs = new LinkedHashMap<>(base.preferences());
        prefs.putAll(over.preferences());
        Map<String, Selector> sel = new LinkedHashMap<>(base.selectors());
        sel.putAll(over.selectors());
        Map<String, String> code = new LinkedHashMap<>(base.code());
        code.putAll(over.code());
        return new Script(over.name() != null ? over.name() : base.name(),
            over.description().isEmpty() ? base.description() : over.description(), prefs,
            mergeBy(base.nodes(), over.nodes(), NodeDecl::param), concat(base.couplings(), over.couplings()),
            mergeBy(base.sequences(), over.sequences(), SeqDecl::var),
            mergeBy(base.edges(), over.edges(), EdgeDecl::var),
            over.network().isEmpty() ? base.network() : over.network(), sel, code, List.of(), over.source());
    }

    static <T> List<T> mergeBy(List<T> base, List<T> over, java.util.function.Function<T, String> key) {
        Map<String, T> m = new LinkedHashMap<>();
        base.forEach(x -> m.put(key.apply(x), x));
        over.forEach(x -> m.put(key.apply(x), x));
        return List.copyOf(m.values());
    }

    static <T> List<T> concat(List<T> a, List<T> b) {
        List<T> r = new ArrayList<>(a);
        r.addAll(b);
        return r;
    }
}
