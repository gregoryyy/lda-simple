// lda-simple: LDA / ILDA Gibbs samplers (2011) and the NoMM Gibbs meta-sampler (2026).
// Build: ./gradlew build   Run: ./gradlew run --args="--help"   Dist: ./gradlew dist
plugins {
    java
    application
}

group = "org.knowceans"
version = "2026.1"

java {
    toolchain { languageVersion = JavaLanguageVersion.of(25) }
}

repositories { mavenCentral() }

sourceSets {
    // samplers emitted by the meta-sampler from models/*.mxn (see task generateSamplers)
    val generated = create("generated") {
        java.srcDir("src/generated/java")
        compileClasspath += sourceSets.main.get().output
        runtimeClasspath += sourceSets.main.get().output
    }
    test {
        compileClasspath += generated.output
        runtimeClasspath += generated.output
    }
}

configurations.getByName("generatedImplementation") {
    extendsFrom(configurations.implementation.get())
}

dependencies {
    // binary libraries without a Maven coordinate go to lib/
    implementation(fileTree("lib") { include("*.jar") })
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.launcher)
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    // 2011 sources use raw types and deprecated APIs; keep the build quiet
    options.compilerArgs.addAll(listOf("-nowarn", "-Xlint:none"))
}

application {
    mainClass = "org.knowceans.topics.TopicRun"
    applicationDefaultJvmArgs = listOf("-Xmx2g", "-Djava.awt.headless=true")
}

tasks.test {
    useJUnitPlatform()
    maxHeapSize = "2g"
    testLogging { events("failed"); exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
}

// ---- meta-sampler ------------------------------------------------------------

tasks.register<JavaExec>("generateSamplers") {
    group = "mixnet"
    description = "Generates Gibbs samplers from models/*.mxn into src/generated/java"
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass = "org.knowceans.mixnet.MixNetKernelGenerator"
    args("--no-run", "--out", "src/generated/java", "models")
    inputs.dir("models")
    outputs.dir("src/generated/java")
}

tasks.register<JavaExec>("eval") {
    group = "mixnet"
    description = "Compares generated samplers against the 2011 reference implementations"
    classpath = sourceSets["generated"].runtimeClasspath + sourceSets.main.get().runtimeClasspath
    mainClass = "org.knowceans.mixnet.eval.Compare"
    args(providers.gradleProperty("evalArgs").getOrElse("").split(" ").filter { it.isNotBlank() })
    maxHeapSize = "3g"
}

// ---- distribution: dist/lda-simple.jar (self-contained, runnable) -------------

val fatJar = tasks.register<Jar>("fatJar") {
    group = "distribution"
    description = "Runnable jar with all samplers and the meta-sampler"
    archiveFileName = "lda-simple.jar"
    destinationDirectory = layout.projectDirectory.dir("dist")
    manifest { attributes("Main-Class" to "org.knowceans.topics.TopicRun") }
    from(sourceSets.main.get().output, sourceSets["generated"].output)
    from(configurations.runtimeClasspath.get().filter { it.exists() }.map { if (it.isDirectory) it else zipTree(it) })
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
}

tasks.register("dist") {
    group = "distribution"
    description = "Builds dist/lda-simple.jar"
    dependsOn(fatJar)
}

// generated sources are committed; regeneration is explicit (./gradlew generateSamplers)
tasks.named("compileGeneratedJava") { mustRunAfter("generateSamplers") }
tasks.named("javadoc") { mustRunAfter("generateSamplers") }

tasks.register<JavaExec>("evalModels") {
    group = "mixnet"
    description = "Trains the generated samplers on NIPS and reports held-out perplexities (-PevalArgs=\"iter docs seed\")"
    classpath = sourceSets["generated"].runtimeClasspath
    mainClass = "org.knowceans.mixnet.eval.ModelRuns"
    args((findProperty("evalArgs") as String? ?: "100 0 4711").split(" "))
    jvmArgs("-Xmx4g")
}

tasks.register<JavaExec>("evalSubSequences") {
    group = "mixnet"
    description = "LDCC against LDA on the synthetic segmented corpus (-PevalArgs=\"iter seeds [corpus K L]\")"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass = "org.knowceans.mixnet.eval.SubSequenceRuns"
    args((findProperty("evalArgs") as String? ?: "200 5").split(" "))
    jvmArgs("-Xmx4g")
}

tasks.register<JavaExec>("evalIlda") {
    group = "topics"
    description = "ILDA (HDP) convergence runs against LDA (-PevalArgs=\"iter seeds [bars|tehbars|corpus [docs [first [splitMerge [report]]]]] [--beta=0.5 ...]\")"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass = "org.knowceans.topics.IldaRuns"
    args((findProperty("evalArgs") as String? ?: "500 5").split(" "))
    jvmArgs("-Xmx4g")
}

tasks.register<JavaExec>("ildaMovie") {
    group = "topics"
    description = "ILDA on bars as an animated GIF (-PevalArgs=\"iter every splitMerge seed [out]\")"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass = "org.knowceans.topics.IldaMovie"
    args((findProperty("evalArgs") as String? ?: "300 10 0 1").split(" "))
    systemProperty("java.awt.headless", "true")
}

// API documentation of all sources, including the generated samplers: build/docs/javadoc
tasks.javadoc {
    source(sourceSets["generated"].allJava)
    classpath += sourceSets["generated"].compileClasspath
    (options as StandardJavadocDocletOptions).apply {
        encoding = "UTF-8"
        windowTitle = "lda-simple"
        docTitle = "lda-simple: topic model samplers and the Gibbs meta-sampler"
        // the 2005-2011 sources predate doclint
        addStringOption("Xdoclint:none", "-quiet")
    }
}
