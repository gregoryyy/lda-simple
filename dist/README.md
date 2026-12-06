# dist

`./gradlew dist` builds `lda-simple.jar` here from the local sources: a
runnable jar with all classes, including the generated samplers. The jar is
not committed; build it after checking out or changing the sources.

```sh
./gradlew dist
java -jar dist/lda-simple.jar --help
```
