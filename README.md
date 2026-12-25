# scala-plugin-injector-demo

A third-party IntelliJ plugin that teaches the Scala plugin about the `@data` macro annotation of [data-class](https://github.com/retronym/data-class), written against the extension point the Scala plugin offers for this, `SyntheticMembersInjector`, and tested headlessly.

It exists to show what that extension point can and cannot express. `@data` is a useful subject because it does something the extension point was not designed for: it turns plain constructor parameters into public members. The limitations found are listed at the end, each with a repro and the IDE's actual answer, and each is pinned by a test.

Built against IntelliJ IDEA 2025.3 (build 253.33514.17) and the released Scala plugin 2025.3.41, with sbt-idea-plugin 5.1.0-RC5.

## Writing a test

A test is one Scala file. The expectations are comments in it, and the same file is given to the IDE and to real scalac. This is the whole of [explicitModifiers.scala](src/test/cases/dataclass/explicitModifiers.scala):

```scala
import dataclass.data

@data class Foo(val n: Int, private val secret: String, plain: Boolean) {
  def reveal: String = secret
  def revealOther(other: Foo): String = other.secret
}

object Use {
  val foo = Foo(1, "x", true)
  val n: Int = foo.n
  val plain: Boolean = foo.plain
  val updated: Foo = foo.withSecret("y")
  val secret = foo.secret  // error: cannot be accessed
}
```

To add a test, add a file to [src/test/cases/dataclass](src/test/cases/dataclass). Nothing else changes; the suite lists the directory.

| marker | meaning |
|---|---|
| no marker on a line | neither scalac nor the IDE reports an error on that line |
| `// error` | both report an error on that line |
| `// error: fragment` | and scalac's message contains the fragment |
| `/*<*/expr/*>: T*/` | scalac proves the type of `expr` is `T`, and the IDE shows `T` |
| `/*<*/expr/*>. a, b, !c*/` | `expr.a` and `expr.b` exist for scalac and are offered by completion; `expr.c` does not exist and is not offered |
| `// ide-only-error: reason` | known limitation: scalac accepts the line, the IDE reports an error |
| `// scalac-only-error: reason` | known limitation: scalac rejects the line, the IDE reports nothing |
| `/*<*/expr/*>: T; ide: U*/` | known limitation: the type is `T`, the IDE shows `U` |

Both sides are held to the same markers, so a file without the three limitation markers passes only when the IDE and scalac agree, and nobody writes down or maintains what the IDE prints. A limitation marker is itself checked: when the IDE stops reporting an `ide-only-error`, the test fails and says to remove the marker.

A failure names the file, the line and the side that disagrees. While the `@data` cases were being converted to this format, the kit reported:

```text
applyHasNoDefaults.scala:6: scalac reports an error on a line that is not marked: not enough arguments for constructor Foo: (n: Int, s: String): Foo.
```

The line was `new Foo(s = "")` for `@data class Foo(n: Int = 0, s: String)`, which the hand-written expectations had assumed to compile. `@data` removes the default arguments from the primary constructor, and that became limitation 5 below.

A suite for another library is ten lines ([DataClassCases.scala](src/test/scala/demo/dataclass/DataClassCases.scala)):

```scala
class DataClassCases(file: Path) extends CaseTest(file, DataClassCases.Config)

object DataClassCases {
  val Config: KitConfig = KitConfig(
    libraryJars   = KitConfig.classpathProperty("demo.library.classpath"),
    scalacJars    = KitConfig.classpathProperty("demo.scalac.classpath"),
    scalacOptions = Seq("-Ymacro-annotations"),
  )

  def suite(): Test = CaseTest.suite("data-class", Path.of(sys.props("demo.cases"), "dataclass"))(new DataClassCases(_))
}
```

For a compiler plugin, `scalacOptions` would carry `-Xplugin:...`. Leaving `scalacJars` empty skips scalac, and the markers are then checked against the IDE alone.

What the markers cannot say is tested the ordinary way, with the same fixture: which element a reference resolves to, where navigation leads, what a reference search finds ([DataClassCodeInsightTest](src/test/scala/demo/dataclass/DataClassCodeInsightTest.scala), [FieldStrategyTest](src/test/scala/demo/dataclass/FieldStrategyTest.scala)).

### How the kit works

The kit is the package [testkit](src/test/scala/testkit) (about 400 lines) plus [ScalacDriver](fixtures/src/main/scala/testkit/ScalacDriver.scala). It does not depend on the demo and can be copied.

The Scala plugin tests its own injectors with `ScalaLightCodeInsightFixtureTestCase`, `ScalaSDKLoader` and `IvyManagedLoader`. Those classes are in the Scala plugin's test sources and are not in the released plugin (none of the jars in `custom-plugins/Scala/lib` contains them), so a third-party plugin cannot use them. The platform's mock JDK is also missing: it is part of the IntelliJ sources and not of the distribution.

- **IDE side.** `ScalaFixtureTestCase` sits on the platform's `LightJavaCodeInsightFixtureTestCase`. sbt resolves the libraries and passes the jar paths as system properties. The project descriptor attaches scala-library to the light module as a library of kind "Scala SDK" (`ScalaLibraryType`, `ScalaLibraryProperties`, both in the released plugin), which is what makes the Scala plugin treat the module as Scala 2.13. The JDK is the one running the tests.
- **scalac side.** `ScalacDriver` runs the compiler in the test JVM, in a class loader of its own, up to `refchecks`, and returns the errors with their lines. A type marker is rewritten to `testkit.Expect.tpe[T](expr)`, which compiles only if the type of `expr` is `T`. A members marker is rewritten to an import of the listed names from `expr`; each name marked absent is checked by a separate compilation that must fail on that line.
- **JUnit.** `CaseTest.suite` builds one test per file, so a failure is reported under the file's name.

scalac reports the errors of one phase at a time: when a file has type errors, errors that only `refchecks` would find do not appear. A case that is about such an error should not contain others.

Two problems in the build cost time and are worked around in `build.sbt`:

- The test JVM loads the plugin from the packaged jar in `target/plugin` (`-Dplugin.path`), not from `target/classes`. `sbt test` repackages first, `sbt testOnly` does not, so `testOnly` ran the previously packaged injector.
- Even when packaging ran, a recompiled class was left out of the jar (sbt-idea-plugin's incremental packaging). The build deletes `target/plugin` before packaging.

## Running the tests

sbt must run on JDK 21. The first run downloads the IDE and the Scala plugin (about 2.8 GB unpacked under `~/.data-class-injector-demoPluginIC`); the appendix lists everything fetched.

```bash
sbt test
```

```bash
sbt "testOnly demo.dataclass.DataClassHighlightingTest"
```

On the machine this was written on:

```bash
J=$HOME/.sdkman/candidates/java/21.0.12+1.1-tem; PATH=$J/bin:$PATH JAVA_HOME=$J sbt --java-home $J -batch -Dsbt.server.autostart=false test
```

## Writing an injector plugin

Three pieces.

**The build** ([build.sbt](build.sbt)) names the IDE build and depends on the released Scala plugin as a plugin, not as a library:

```scala
ThisBuild / intellijBuild    := "253.33514.17"
ThisBuild / intellijPlatform := IntelliJPlatform.IdeaCommunity

intellijPlugins ++= Seq(
  "com.intellij.java".toPlugin,
  "org.intellij.scala:2025.3.41".toPlugin,
)
```

**The descriptor** ([plugin.xml](src/main/resources/META-INF/plugin.xml)) declares the dependency and registers the injector in the Scala plugin's namespace:

```xml
<depends>org.intellij.scala</depends>

<extensions defaultExtensionNs="org.intellij.scala">
    <syntheticMemberInjector implementation="demo.dataclass.DataClassInjector"/>
</extensions>
```

**The injector** ([DataClassInjector.scala](src/main/scala/demo/dataclass/DataClassInjector.scala)) extends `SyntheticMembersInjector`. The Scala plugin calls it for every class, trait and object, and it answers with Scala source text, which the Scala plugin parses and adds to the class:

| `@data` does | hook method | injected text for `@data class Foo(n: Int, s: String)` |
|---|---|---|
| extends `Product with Serializable` | `injectSupers` | `_root_.scala.Product`, `_root_.scala.Serializable` |
| each parameter is a public `val` | `injectMembers` | `val n: Int = ???` |
| `withX` per field | `injectFunctions` on the class | `def withN(n: Int): Foo = ???` |
| a companion, created if absent | `needsCompanionObject` | `true` |
| `apply` overloads, including the `@since` ones | `injectFunctions` on the companion | `def apply(n: Int, s: String): Foo = ???` |
| no `copy`, no `unapply` | nothing | |
| the class is final | not expressible | |
| the primary constructor loses its default arguments | not expressible | |

Things that are not obvious from the signature of the hook:

- The injector works from source text and PSI structure. It runs while the members of the class are being computed, so it should not resolve references or ask for types of the class it is injecting into. Types are copied as the text the user wrote.
- The injected text is resolved as if it were written in the class, so the class's type parameters are in scope and names should otherwise be written from `_root_`.
- The companion is a separate call. `injectFunctions` is called with the object (real or synthetic) and finds the annotated class through `fakeCompanionClassOrCompanionClass`.
- A parent added with `injectSupers` brings its abstract members. `Product` needs `canEqual`, `productArity` and `productElement` injected as well, otherwise every `@data` class is reported with "Class 'Foo' must either be declared abstract or implement abstract member 'canEqual(that: Any): Boolean' in 'scala.Equals'".
- The logic of the macro has to be written a second time. For `@data` that is the rule for which prefixes of the parameter list get an `apply` overload, and the `apply`, `optionSetters` options of the annotation.

## Limitations of the hook

### 1. A constructor parameter and the member injected for it are both in scope in the class body

This is the central one. The Scala plugin already treats a constructor parameter as visible throughout the class body, including through `this.n` and `other.n`. The injected `val n` is added next to it, and nothing lets the injector say that the member is the parameter. A reference from the body then has two targets.

```scala
import dataclass.data

@data class Foo(n: Int, s: String) {
  def bare: Int = n
  def viaThis: Int = this.n
  def viaOther(other: Foo): Int = other.n
  def sum(other: Foo): Int = n + other.n
  def bump: Foo = withN(n + 1)
  val twice: Int = n * 2
  def text: String = s + ":" + n
  class Inner {
    def bare: Int = n
    def qualified: Int = Foo.this.n
  }
}
```

scalac compiles this. The IDE reports:

```text
def viaThis: Int = this.n               | Cannot resolve symbol n
def viaOther(other: Foo): Int = other.n | Cannot resolve symbol n
def sum(other: Foo): Int = n + other.n  | Cannot resolve overloaded method 'n'
def sum(other: Foo): Int = n + other.n  | Cannot resolve symbol n
def bump: Foo = withN(n + 1)            | Cannot resolve overloaded method 'n'
val twice: Int = n * 2                  | Cannot resolve overloaded method 'n'
def text: String = s + ":" + n          | Cannot resolve overloaded method 's'
def text: String = s + ":" + n          | Cannot resolve overloaded method 'n'
def qualified: Int = Foo.this.n         | Cannot resolve symbol n
```

A bare `n` used on its own (`def bare: Int = n`) is not highlighted, but it also has two targets and no type: asking for the type of `n` in `def m = n` gives "Cannot resolve expression". Completion after `this.` offers each field twice.

The same happens when the parameter implements an inherited abstract member (`@data class Foo(n: Int, label: String) extends Base(0L) with HasN`, body `describe + label + id`: "Cannot resolve overloaded method 'label'"), and for a second parameter list.

No choice inside the hook avoids it. `FieldStrategyTest` runs the same two files under each option:

| field surfaced as | `foo.n` from outside | `this.n`, `other.n` in the body |
|---|---|---|
| `injectMembers("val n: Int = ???")` | resolves, type `Int` | Cannot resolve symbol n |
| `injectFunctions("def n: Int = ???")` | resolves, type `Int` | Cannot resolve symbol n |
| nothing | Cannot resolve symbol n | resolves to the parameter |

The plugin uses the first, which is the one that matches scalac for users of the class.

Tests: cases `insideBody`, `nestedClass`, `implementsInherited`, `twoParameterLists`; `FieldStrategyTest`; `DataClassCodeInsightTest.testKnownLimitation_*TwoTargets`, `_completionInBodyOffersEachFieldTwice`.

### 2. An injected member has no link to the source element it stands for

```scala
import dataclass.data

@data class Foo(n: Int, s: String) {
  def bare = n
  def viaThis = this.n
  def viaOther(other: Foo) = other.n
}
object Use { val foo: Foo = ???; foo.n; Foo(n = 1, s = "") }
```

`foo.n` resolves to the injected `val n`, which is not in any file; its navigation element is the injected element itself, not the parameter. Searching for references to the parameter `n` finds the three uses in the body and neither `foo.n` nor the named argument `n = 1`. Find Usages and Rename on the parameter therefore miss every use of the field from outside the class.

Tests: `DataClassCodeInsightTest.testKnownLimitation_fieldReferenceFromOutsideDoesNotLeadToTheParameter`, `_usagesOfTheParameterMissUsesFromOutside`.

### 3. Modifiers of the class cannot be changed

`@data` makes the class final. The hook can add parents and members but not modifiers.

```scala
import dataclass.data

@data class Foo(n: Int, s: String)

class Sub extends Foo(1, "") {
  def inherited: Int = n
}
```

scalac: `illegal inheritance from final class Foo`. The IDE reports nothing.

Tests: case `isFinal`, `DataClassCodeInsightTest.testKnownLimitation_classIsNotFinal`.

### 4. The annotation is recognised by its simple name

The bundled injectors find their annotation with `findAnnotationNoAliases`, which compares the last segment of the name, and this plugin does the same. An unrelated annotation with the same name is taken for `dataclass.data`.

```scala
class data extends scala.annotation.StaticAnnotation

@data class Foo(n: Int)

object Use {
  val foo = Foo(1)
}
```

scalac: `not found: value Foo`. The IDE reports nothing. This is a property of how injectors are written rather than of the hook's signature: resolving the annotation from inside the injector was not tried, because the injector runs while the class's members are being computed.

Test: case `unrelatedAnnotation`.

### 5. Constructor parameters cannot be changed

`@data` removes the default arguments from the primary constructor and adds secondary constructors and `apply` overloads for the arities it wants to keep binary compatible. The hook can add the `apply` overloads but cannot touch the parameters the user wrote.

```scala
import dataclass._

@data class Foo(n: Int, d: Double, @since("1.1") s: String = "", b: Boolean = false)

object Use {
  val viaNewV1 = new Foo(1, 2.0)
  val viaNewV1_5 = new Foo(1, 2.0, "s")
}
```

scalac accepts the first and rejects the second (`multiple constructors for Foo with alternatives ...`); likewise `new Foo(s = "")` for `@data class Foo(n: Int = 0, s: String)` is `not enough arguments for constructor Foo`. The IDE accepts all of them, because it still sees the defaults.

Tests: cases `since`, `applyHasNoDefaults`.

## What was not verified

- The plugin was only exercised through the headless tests. It was not installed in a running IDE, so what the editor does on Ctrl-click or Rename is inferred from the resolve and reference-search results above.
- Scala 2.13 only. Macro annotations do not exist in Scala 3.
- `SyntheticMembersInjector.injectMembers` drops any injected member that has the `override` modifier (read in the Scala plugin's source, not exercised here).
- `@data(cachedHashCode = true)`, `settersCallApply`, and the secondary constructors that `@since` generates are not modelled. In the Scala plugin's source, `ScConstructorOwner.secondaryConstructors` includes injected functions, so `injectFunctions("def this(...) = ...")` may add them; that was not tried, and it would not remove the defaults.

## Appendix: what the build and the tests need from outside

Everything below is fetched on the first `sbt test`. After that the tests ran with every outbound connection refused (`-Dsbt.offline=true` and the JVM's HTTP proxy pointed at a closed port): all suites passed, and the only trace was a logged `failed get latest verifier version: Connection refused` from sbt-idea-plugin. So the tests can run from pre-populated directories: `~/.data-class-injector-demoPluginIC/sdk`, the Coursier cache and `~/.sbt/boot`.

| what | coordinates or URL | repository | size | needed? |
|---|---|---|---|---|
| IntelliJ IDEA Community distribution | `com.jetbrains.intellij.idea:ideaIC:253.33514.17` (zip) | `cache-redirector.jetbrains.com/intellij-repository/releases` | 620 MB zip, 2.1 GB unpacked (`lib` 912 MB, `plugins` 1.2 GB) | yes; it contains the platform, the Java plugin and the test framework |
| IntelliJ test framework | `lib/testFramework.jar` inside the distribution | same zip | 7 MB | yes; not a separate download |
| IntelliJ sources | `ideaIC-253.33514.17-sources.jar` | same | 187 MB | no; set `intellijAttachSources := false` |
| JetBrains Runtime | `jbr_jcef-21.0.10-osx-aarch64-b1163.110.tar.gz` (per OS and architecture) | `cache-redirector.jetbrains.com/intellij-jbr` | 218 MB, 470 MB unpacked | avoidable in principle: sbt-idea-plugin forks the test JVM on it by default (`jbrInfo`); not tried with another JDK 21 |
| Scala plugin | `org.intellij.scala:2025.3.41` (`scala-intellij-bin-2025.3.41.zip`) | `plugins.jetbrains.com` (Marketplace) | 85 MB | yes |
| sbt | `org.scala-sbt:sbt:1.11.7` and its Scala 2.12.20 | Maven Central | about 80 MB in `~/.sbt/boot` | yes, or any build tool that can put the IDE jars on a classpath |
| sbt-idea-plugin | `org.jetbrains.scala:sbt-idea-plugin:5.1.0-RC5` with about 60 transitive jars (Coursier, Bouncy Castle, plexus-archiver, kotlin-stdlib, marketplace-zip-signer, ...) | Maven Central | about 40 MB | convenience only; it downloads and unpacks the three items above and computes the classpath and the JVM options below |
| Scala for the test cases | `org.scala-lang:scala-library`, `scala-reflect`, `scala-compiler:2.13.18`, with `org.jline:jline:3.29.0` and `net.java.dev.jna:jna` | Maven Central | 22 MB | scala-library yes; the compiler only for the scalac side of the kit |
| library under test | `io.github.alexarchambault:data-class_2.13:0.2.6` | Maven Central | 56 KB | yes |
| test runner | `junit:junit:4.13.2`, `org.hamcrest:hamcrest-core:1.3`, `com.github.sbt:junit-interface:0.13.3`, `org.scala-sbt:test-interface:1.0`, `org.opentest4j:opentest4j:1.3.0` | Maven Central | under 1 MB | JUnit 4 and opentest4j yes (the IDE's test framework uses both); junit-interface is sbt's adapter |

The test JVM is forked on the JBR with the IDE's `lib` jars, the Java plugin's and the Scala plugin's jars and the test classes on the classpath. sbt-idea-plugin supplies about fifty system properties and JVM flags copied from the IDE's own launcher, plus 49 `--add-opens` / `--add-exports`. `sbt "show root/Test/javaOptions"` prints them. The ones that tie the JVM to files on disk are:

```text
-Xbootclasspath/a:<sdk>/lib/nio-fs.jar
-Djava.nio.file.spi.DefaultFileSystemProvider=com.intellij.platform.core.nio.fs.MultiRoutingFileSystemProvider
-Dintellij.platform.runtime.repository.path=<sdk>/modules/module-descriptors.dat
-Djna.boot.library.path=<sdk>/lib/jna/aarch64
-Dpty4j.preferred.native.folder=<sdk>/lib/pty4j
-Dskiko.library.path=<sdk>/lib/skiko-awt-runtime-all
-Didea.platform.prefix=Idea
-Didea.paths.selector=IdeaIC2025.3
-Dplugin.path=<project>/target/plugin/data-class-injector-demo     the plugin under test, as packaged
-Didea.plugins.path=<sdk>/custom-plugins                           where the Scala plugin was unpacked
-Didea.system.path=~/.data-class-injector-demoPluginIC/test-system indexes and caches
-Didea.config.path=~/.data-class-injector-demoPluginIC/test-config
-Didea.log.path=~/.data-class-injector-demoPluginIC/test-system/log
-Didea.use.core.classloader.for.plugin.path=true
-Didea.force.use.core.classloader=true
-Xmx2048m
```

The build adds four of its own:

```text
-DNO_FS_ROOTS_ACCESS_CHECK=true       lets the fixture read the JDK and the library jars, which are outside the test project
-Ddemo.cases=<project>/src/test/cases
-Ddemo.library.classpath=...          scala-library and data-class: the classpath of a test case, for the IDE and for scalac
-Ddemo.scalac.classpath=...           scala-compiler and testkit.ScalacDriver
```
