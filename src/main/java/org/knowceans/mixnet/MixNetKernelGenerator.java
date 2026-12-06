/*
 * (C) 2026, lda-simple revival of the Gibbs meta-sampler (Heinrich 2009/2012). GPL v3.
 */
package org.knowceans.mixnet;

import java.lang.reflect.Method;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.FileObject;
import javax.tools.ForwardingJavaFileManager;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileManager;
import javax.tools.JavaFileObject;
import javax.tools.SimpleJavaFileObject;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;

import org.knowceans.mixnet.gen.Diagram;
import org.knowceans.mixnet.gen.SamplerGenerator;
import org.knowceans.mixnet.model.Analyzer;
import org.knowceans.mixnet.model.MixNet;
import org.knowceans.mixnet.model.UnsupportedStructureException;
import org.knowceans.mixnet.spec.ScriptParser;

/**
 * Gibbs meta-sampler for mixture networks (networks of mixed membership,
 * NoMMs, in Heinrich 2012, Ch. 6 and App. C): reads mixture-network scripts
 * (.mxn) and generates Gibbs samplers. The pipeline is a composition of pure
 * functions
 *
 * <pre>
 *   text --ScriptParser--> Script --Analyzer--> MixNet --SamplerGenerator--> AST --JavaRenderer--> Java
 * </pre>
 *
 * Usage: {@code MixNetKernelGenerator [--out dir] [--print] [--run|--no-run] [--args "..."]
 * [--diagram mermaid|dot] model.mxn|dir ...}
 */
public final class MixNetKernelGenerator {

    private MixNetKernelGenerator() {}

    /** parse, analyse and generate: script text to Java source */
    public static String generate(String scriptText, String source) {
        return SamplerGenerator.generateSource(analyse(scriptText, source));
    }

    public static MixNet analyse(String scriptText, String source) {
        return Analyzer.analyse(ScriptParser.parse(scriptText, source));
    }

    public static void main(String[] args) throws Exception {
        Path out = null;
        boolean print = false, run = false, noRun = false;
        List<Path> inputs = new ArrayList<>();
        List<String> runArgs = new ArrayList<>();
        String diagram = null;
        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--out", "-o" -> out = Path.of(args[++i]);
                case "--print", "-p" -> print = true;
                case "--run", "-r" -> run = true;
                case "--no-run" -> noRun = true;
                case "--args" -> runArgs.addAll(List.of(args[++i].trim().split("\\s+")));
                case "--diagram", "-d" -> diagram = args[++i];
                case "--help", "-h" -> {
                    usage();
                    return;
                }
                default -> inputs.add(Path.of(args[i]));
            }
        }
        if (inputs.isEmpty()) {
            usage();
            System.exit(1);
        }
        List<Path> files = new ArrayList<>();
        List<Path> explicit = inputs.stream().filter(p -> !Files.isDirectory(p)).toList();
        for (Path p : inputs) {
            if (Files.isDirectory(p)) try (Stream<Path> s = Files.list(p)) {
                s.filter(f -> f.toString().endsWith(".mxn")).sorted().forEach(files::add);
            }
            else files.add(p);
        }
        if (diagram != null) {
            // diagrams work on the script syntax, also for structures the generator rejects
            var utf8 = new java.io.PrintStream(System.out, true, java.nio.charset.StandardCharsets.UTF_8);
            for (Path f : files) {
                var script = ScriptParser.parse(Files.readString(f), f.toString());
                utf8.println("dot".equals(diagram) ? Diagram.dot(script) : Diagram.mermaid(script));
            }
            return;
        }
        int failed = 0;
        // generated classes per package, for package-info.java (directory mode)
        java.util.Map<String, List<String>> generated = new java.util.TreeMap<>();
        for (Path f : files) {
            try {
                MixNet net = analyse(Files.readString(f), f.toString());
                String src = SamplerGenerator.generateSource(net);
                String fqn = net.options().pkg() + "." + net.className();
                if (out != null) {
                    Path target = out.resolve(fqn.replace('.', '/') + ".java");
                    Files.createDirectories(target.getParent());
                    Files.writeString(target, src);
                    System.err.println(f + " -> " + target);
                    generated.computeIfAbsent(net.options().pkg(), k -> new ArrayList<>()).add(net.className() + " "
                        + f.getFileName() + " " + net.name());
                }
                if (print || out == null && !run) System.out.println(src);
                if (run || net.options().runModel() && !noRun) runModel(fqn, src, runArgs.toArray(String[]::new));
            } catch (UnsupportedStructureException e) {
                // a script for a structure not generated yet: skipped when a directory is processed
                System.err.println((explicit.contains(f) ? "error: " : "skipped: ") + e.getMessage());
                if (explicit.contains(f)) failed++;
            } catch (IllegalArgumentException e) {
                System.err.println("error: " + e.getMessage());
                failed++;
            }
        }
        if (out != null && inputs.stream().anyMatch(Files::isDirectory))
            for (var e : generated.entrySet()) {
                Path target = out.resolve(e.getKey().replace('.', '/') + "/package-info.java");
                Files.writeString(target, packageInfo(e.getKey(), e.getValue()));
                System.err.println("package " + e.getKey() + " -> " + target);
            }
        if (failed > 0) System.exit(2);
    }

    /** javadoc of a package of generated samplers; entries "Class script.mxn MODEL" */
    static String packageInfo(String pkg, List<String> entries) {
        StringBuilder b = new StringBuilder("""
            /**
             * Gibbs samplers generated by the mixture-network Gibbs meta-sampler ({@link
             * org.knowceans.mixnet.MixNetKernelGenerator}, lda-simple 2026 re-creation of
             * Heinrich 2009/2012) from the model scripts in {@code models/}. Do not edit:
             * change the script and regenerate with {@code ./gradlew generateSamplers}.
             * Every class has the functions of Heinrich (2012), Fig. 6.5, and a factory
             * {@code create(filebase, ndocs, rand)}; its class comment documents the
             * network, the structures and the dependency groups. See {@code docs/MODELS.md}.
             *
             * <table>
             * <caption>generated samplers</caption>
             * <tr><th>class</th><th>model</th><th>script</th></tr>
            """);
        for (String e : entries) {
            String[] p = e.split(" ", 3);
            b.append(" * <tr><td>{@link ").append(p[0]).append("}</td><td>").append(p[2]).append("</td><td>{@code models/")
                .append(p[1]).append("}</td></tr>\n");
        }
        return b.append(" * </table>\n */\npackage ").append(pkg).append(";\n").toString();
    }

    static void usage() {
        System.err.println("""
            Gibbs meta-sampler for mixture networks (scripts .mxn; NoMMs in Heinrich 2012)
            usage: MixNetKernelGenerator [options] model.mxn|dir ...
              --out dir      write generated sources to dir/<package path>/<Class>.java
              --print        print generated sources to stdout (default without --out)
              --run          compile in memory and run the sampler's main (option runModel = 1)
              --no-run       do not run models with runModel = 1
              --args "..."   arguments for main: [corpus base [iterations [seed]]]
              --diagram f    print the mixture-network diagram instead (f = mermaid or dot)""");
    }

    // ---- in-memory compilation (option runModel) -------------------------------

    /** compile a generated class in memory against the current classpath */
    public static Class<?> compile(String fqn, String source) throws ClassNotFoundException {
        JavaCompiler jc = ToolProvider.getSystemJavaCompiler();
        if (jc == null) throw new IllegalStateException("no system Java compiler (JDK required)");
        Map<String, byte[]> classes = new HashMap<>();
        DiagnosticCollector<JavaFileObject> diag = new DiagnosticCollector<>();
        StandardJavaFileManager std = jc.getStandardFileManager(diag, null, null);
        JavaFileManager fm = new ForwardingJavaFileManager<>(std) {
            @Override
            public JavaFileObject getJavaFileForOutput(Location l, String name, JavaFileObject.Kind k, FileObject s) {
                return new SimpleJavaFileObject(URI.create("mem:///" + name.replace('.', '/') + k.extension), k) {
                    @Override
                    public java.io.OutputStream openOutputStream() {
                        return new java.io.ByteArrayOutputStream() {
                            @Override
                            public void close() {
                                classes.put(name, toByteArray());
                            }
                        };
                    }
                };
            }
        };
        JavaFileObject unit = new SimpleJavaFileObject(URI.create("string:///" + fqn.replace('.', '/') + ".java"),
            JavaFileObject.Kind.SOURCE) {
            @Override
            public CharSequence getCharContent(boolean ignore) {
                return source;
            }
        };
        List<String> opts = List.of("-classpath", System.getProperty("java.class.path"), "-nowarn");
        boolean ok = jc.getTask(null, fm, diag, opts, null, List.of(unit)).call();
        if (!ok) {
            StringBuilder b = new StringBuilder("compilation of " + fqn + " failed:\n");
            for (Diagnostic<?> d : diag.getDiagnostics())
                b.append("  line ").append(d.getLineNumber()).append(": ").append(d.getMessage(null)).append("\n");
            throw new IllegalArgumentException(b.toString());
        }
        // child-first for the compiled classes: a class of the same name on the
        // classpath (e.g. in src/generated) must not shadow the fresh one
        ClassLoader cl = new ClassLoader(MixNetKernelGenerator.class.getClassLoader()) {
            @Override
            protected synchronized Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
                byte[] b = classes.get(name);
                if (b == null) return super.loadClass(name, resolve);
                Class<?> c = findLoadedClass(name);
                return c != null ? c : defineClass(name, b, 0, b.length);
            }
        };
        return cl.loadClass(fqn);
    }

    static void runModel(String fqn, String src, String[] args) throws Exception {
        Method main = compile(fqn, src).getMethod("main", String[].class);
        main.invoke(null, (Object) args);
    }
}
