# lib/

Binary libraries without a Maven coordinate. The build picks up any
`lib/*.jar` (`implementation(fileTree("lib"))` in `build.gradle.kts`).

It is empty at the moment:

* The knowceans-tools dependency classes are kept as source in
  `src/main/java/org/knowceans/{corpus,util}`, in their 2011 versions.
* JUnit comes from Maven Central through the version catalog
  (`gradle/libs.versions.toml`).

Prefer a Maven coordinate in the version catalog. Use `lib/` only for jars
that are not published anywhere.
