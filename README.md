# scala-plugin-injector-demo

A third-party IntelliJ plugin that teaches the Scala plugin about the `@data` macro annotation of [data-class](https://github.com/retronym/data-class), written against the extension point the Scala plugin offers for this, `SyntheticMembersInjector`, and tested headlessly.

It exists to show what that extension point can and cannot express. `@data` is a useful subject because it does something the extension point was not designed for: it turns plain constructor parameters into public members. The limitations found are listed at the end, each with a repro and the IDE's actual answer, and each is pinned by a test.

Built against IntelliJ IDEA 2025.3 (build 253.33514.17) and the released Scala plugin 2025.3.41, with sbt-idea-plugin 5.1.0-RC5.

## Running the tests

sbt must run on JDK 21. The first run downloads the IDE and the Scala plugin (about 3.4 GB under `~/.data-class-injector-demoPluginIC`).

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

Things that are not obvious from the signature of the hook:

- The injector works from source text and PSI structure. It runs while the members of the class are being computed, so it should not resolve references or ask for types of the class it is injecting into. Types are copied as the text the user wrote.
- The injected text is resolved as if it were written in the class, so the class's type parameters are in scope and names should otherwise be written from `_root_`.
- The companion is a separate call. `injectFunctions` is called with the object (real or synthetic) and finds the annotated class through `fakeCompanionClassOrCompanionClass`.
- A parent added with `injectSupers` brings its abstract members. `Product` needs `canEqual`, `productArity` and `productElement` injected as well, otherwise every `@data` class is reported with "Class 'Foo' must either be declared abstract or implement abstract member 'canEqual(that: Any): Boolean' in 'scala.Equals'".
- The logic of the macro has to be written a second time. For `@data` that is the rule for which prefixes of the parameter list get an `apply` overload, and the `apply`, `optionSetters` options of the annotation.

## Testing an injector plugin

The Scala plugin tests its own injectors with `ScalaLightCodeInsightFixtureTestCase`, `ScalaSDKLoader` and `IvyManagedLoader`. Those classes are in the Scala plugin's test sources and are not in the released plugin (none of the jars in `custom-plugins/Scala/lib` contains them), so a third-party plugin cannot use them. Two more things the Scala plugin's tests rely on are also missing outside its build: a dependency resolver for test libraries, and the platform's mock JDK, which is part of the IntelliJ sources and not of the distribution.

[DataClassTestBase.scala](src/test/scala/demo/dataclass/DataClassTestBase.scala) is the replacement, about a hundred lines on the platform's `LightJavaCodeInsightFixtureTestCase`:

- sbt resolves scala-library, scala-compiler and data-class in a small `fixtures` project and passes the jar paths to the test JVM as system properties;
- the project descriptor attaches scala-library to the light module as a library of kind "Scala SDK" (`ScalaLibraryType`, `ScalaLibraryProperties`, both in the released plugin), which is what makes the Scala plugin treat the module as Scala 2.13, and data-class as an ordinary module library;
- the JDK is the one running the tests.

The tests are organised around one list of small sources, [Samples.scala](src/test/scala/demo/dataclass/Samples.scala). Each sample records what scalac says and what the IDE says:

- [ScalacAgreementTest](src/test/scala/demo/dataclass/ScalacAgreementTest.scala) runs scalac 2.13.18 with `-Ymacro-annotations` and data-class 0.2.6 on the classpath. Samples marked as accepted must compile, and samples marked as rejected must fail with the recorded message. This is what makes "scalac accepts this" a checked statement.
- [DataClassHighlightingTest](src/test/scala/demo/dataclass/DataClassHighlightingTest.scala) highlights each sample and compares the errors with the recorded ones.
- [DataClassCodeInsightTest](src/test/scala/demo/dataclass/DataClassCodeInsightTest.scala) checks inferred types (`foo.n`, `foo.withN(1)`, `Foo(1, "")`), completion (`withX` and field names, no `copy`, no `unapply`) and what references resolve to.
- [FieldStrategyTest](src/test/scala/demo/dataclass/FieldStrategyTest.scala) compares the three ways of surfacing a field.

A sample where the IDE and scalac disagree carries a `limitation` text, and `ScalacAgreementTest.onlyLimitationsDisagreeWithScalac` fails if a sample disagrees without one, or has one without disagreeing. Tests of a known limitation assert the wrong answer the IDE gives today, so they pass now and fail when the behaviour changes.

Two problems in the build cost time and are worked around in `build.sbt`:

- The test JVM loads the plugin from the packaged jar in `target/plugin` (`-Dplugin.path`), not from `target/classes`. `sbt test` repackages first, `sbt testOnly` does not, so `testOnly` ran the previously packaged injector.
- Even when packaging ran, a recompiled class was left out of the jar (sbt-idea-plugin's incremental packaging). The build deletes `target/plugin` before packaging.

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

Tests: `Samples.insideBody`, `nestedClass`, `implementsInherited`, `twoParameterLists`; `FieldStrategyTest`; `DataClassCodeInsightTest.testKnownLimitation_*TwoTargets`, `_bareReferenceInBodyHasNoType`, `_completionInBodyOffersEachFieldTwice`.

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

Tests: `Samples.isFinal`, `DataClassCodeInsightTest.testKnownLimitation_classIsNotFinal`.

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

Test: `Samples.unrelatedAnnotation`.

## What was not verified

- The plugin was only exercised through the headless tests. It was not installed in a running IDE, so what the editor does on Ctrl-click or Rename is inferred from the resolve and reference-search results above.
- Scala 2.13 only. Macro annotations do not exist in Scala 3.
- `SyntheticMembersInjector.injectMembers` drops any injected member that has the `override` modifier (read in the Scala plugin's source, not exercised here).
- `@data(cachedHashCode = true)`, `settersCallApply`, and the secondary constructors that `@since` generates are not modelled. The constructors are indistinguishable from the primary constructor's defaults for callers.
