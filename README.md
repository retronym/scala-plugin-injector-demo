# scala-plugin-injector-demo

A worked example for people who extend the Scala plugin for IntelliJ to understand a macro or compiler plugin of their own. It is a third-party IntelliJ plugin with a test kit, and it is here for four things:

1. **Show how to use the existing extension point.** `SyntheticMembersInjector` is what the Scala plugin offers for code that a macro or compiler plugin generates. Two injectors use it: one for the `@data` macro annotation of [data-class](https://github.com/retronym/data-class), one for part of what the Optimus entity compiler plugin does to `@entity`, `@event` and `@embeddable` types. See [Writing an injector plugin](#writing-an-injector-plugin) and [Optimus: a compiler plugin as the second subject](#optimus-a-compiler-plugin-as-the-second-subject).
2. **Motivate improvements to the extension point, then use the improved one.** Everything the released hook could not express for these two subjects is a repro with the IDE's actual answer, pinned by a test: [Limitations of the hook](#limitations-of-the-hook). [PR 22 of retronym/intellij-scala](https://github.com/retronym/intellij-scala/pull/22) adds methods to the hook for them, and this branch uses those methods in both injectors: [With the extended hook](#with-the-extended-hook), which ends with a [table of what still disagrees with scalac](#what-is-left-and-what-would-remove-it).
3. **Show how to test such a plugin headlessly.** A test is one Scala file with its expectations in comments, given to both the IDE and real scalac, so the test fails when the IDE and the compiler disagree. No IDE window is opened. See [Writing a test](#writing-a-test).
4. **Show how to choose test examples that reach the edge cases.** A call to a generated member from outside the class passes with almost any injector. See [Choosing cases](#choosing-cases) for the examples that found something, and why.

Built against IntelliJ IDEA 2025.3 (build 253.33514.17) with sbt-idea-plugin 5.1.0-RC5.

**This branch, `extended-hook`, does not build against a released Scala plugin.** It needs a locally built snapshot of the Scala plugin from [PR 22](https://github.com/retronym/intellij-scala/pull/22); [What the branch needs](#what-the-branch-needs) says how to build one and point the build at it. Branch `main` is the same demo against the released Scala plugin 2025.3.41, and everything before [With the extended hook](#with-the-extended-hook) describes the released hook.

## Related

- [PR 22 of retronym/intellij-scala](https://github.com/retronym/intellij-scala/pull/22): the extended hook, what this branch builds against.
- [Guide for extension maintainers](https://github.com/retronym/intellij-scala/blob/injector-hook-model/docs/ide-extensions/optimus-extension-guide.md): [the hook](https://github.com/retronym/intellij-scala/blob/injector-hook-model/docs/ide-extensions/optimus-extension-guide.md#2-the-hook), [rules for an injector](https://github.com/retronym/intellij-scala/blob/injector-hook-model/docs/ide-extensions/optimus-extension-guide.md#3-rules-for-an-injector) (laziness, re-entry), [testing](https://github.com/retronym/intellij-scala/blob/injector-hook-model/docs/ide-extensions/optimus-extension-guide.md#6-testing), [the debugger and code generated after typer](https://github.com/retronym/intellij-scala/blob/injector-hook-model/docs/ide-extensions/optimus-extension-guide.md#9-the-debugger-and-code-generated-after-typer).
- [Timeline of platform and Scala plugin changes, 2025-26](https://github.com/retronym/intellij-scala/blob/injector-hook-model/docs/ide-extensions/timeline-2025-26.md): [timeline](https://github.com/retronym/intellij-scala/blob/injector-hook-model/docs/ide-extensions/timeline-2025-26.md#timeline), [by theme](https://github.com/retronym/intellij-scala/blob/injector-hook-model/docs/ide-extensions/timeline-2025-26.md#by-theme), [risks to an existing extension](https://github.com/retronym/intellij-scala/blob/injector-hook-model/docs/ide-extensions/timeline-2025-26.md#risks-to-an-existing-extension).
- [`SyntheticMembersInjector`](https://github.com/retronym/intellij-scala/blob/injector-hook-model/scala/scala-impl/src/org/jetbrains/plugins/scala/lang/psi/impl/toplevel/typedef/SyntheticMembersInjector.scala), the hook itself, and [its tests](https://github.com/retronym/intellij-scala/tree/injector-hook-model/scala/scala-impl/test/org/jetbrains/plugins/scala/lang/macros) (the `SyntheticMembersInjector*Test` files).

## Writing a test

The guide's view of this: [Testing](https://github.com/retronym/intellij-scala/blob/injector-hook-model/docs/ide-extensions/optimus-extension-guide.md#6-testing).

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
- **Checks on the injector itself** (branch `extended-hook` only, see "With the extended hook"). Every test fails if an injector asked for a type while members were collected or gave an answer that led to the same question again, and every case fails if the text an injector produced has an unresolved reference or a member without a usable type.

scalac reports the errors of one phase at a time: when a file has type errors, errors that only `refchecks` would find do not appear. A case that is about such an error should not contain others.

Two problems in the build cost time and are worked around in `build.sbt`:

- The test JVM loads the plugin from the packaged jar in `target/plugin` (`-Dplugin.path`), not from `target/classes`. `sbt test` repackages first, `sbt testOnly` does not, so `testOnly` ran the previously packaged injector.
- Even when packaging ran, a recompiled class was left out of the jar (sbt-idea-plugin's incremental packaging). The build deletes `target/plugin` before packaging.

## Choosing cases

A case in which code outside the class calls a generated member passes with almost any injector. The cases that found something vary one of these:

- **Where the reference is written.** Inside the class body, through `this`, through another instance, in a nested class, outside (`insideBody`, `nestedClass`, `outside`). A parameter and the member injected for it are both in scope only inside the class, so the first limitation below never shows from outside.
- **What scalac rejects.** An injector that adds too much passes every positive case. Each feature has lines marked `// error`: a constructor call that relies on a removed default (`applyHasNoDefaults`), a subclass of a class the macro makes final (`isFinal`), `copy` and pattern matching on a class that is not a case class (`notACaseClass`), access to a private member (`explicitModifiers`).
- **Types that are not written.** A generated signature that depends on an inferred result type (`inferredResultType`), and type parameters of the class or of a method (`generic`, `genericEntity`).
- **What the user already wrote.** A companion that exists, a member the macro would generate that is already there or inherited, an auxiliary constructor (`existingCompanion`, `userCompanion`, `implementsInherited`, `auxiliaryConstructor`).
- **What must be left alone.** An annotation of the same simple name from another package (`unrelatedAnnotation`, `notOptimus`).
- **Nesting.** The annotated class inside an object or a class (`nestedInObject`, `nestedEntity`).
- **More than errors.** Go to Declaration, Find Usages, Rename and completion have tests of their own in `DataClassCodeInsightTest`, because a member can resolve and type-check and still lead nowhere.
- **Laziness.** An injector is asked for members while the members of the class are being computed. The rules are in the guide: [Rules for an injector](https://github.com/retronym/intellij-scala/blob/injector-hook-model/docs/ide-extensions/optimus-extension-guide.md#3-rules-for-an-injector). If it asks for a type, or for anything that needs the signatures of the class, the question comes back to it; the result is a `StackOverflowError` or slow highlighting, not a wrong answer, and only for some inputs. The kit fails any test in which an injector asks for a type while members are collected, or in which an injector's answer leads to the same question again. Methods with default arguments and methods that override were what triggered it: see [What went wrong on the way](#what-went-wrong-on-the-way).
- **Mistakes in generated text.** The IDE shows no error for a mistake inside injected text; it shows a wrong type somewhere else, or nothing. The kit runs the plugin's annotator over every injected member of every case: see [Checks on injected text](#checks-on-injected-text).

## Running the tests

sbt must run on JDK 21. The first run downloads the IDE and the Scala plugin (about 2.8 GB unpacked under `~/.data-class-injector-demoPluginIC`); the appendix lists everything fetched.

```bash
sbt test
```

```bash
sbt "testOnly demo.optimus.OptimusCases"
```

On the machine this was written on:

```bash
J=$HOME/.sdkman/candidates/java/21.0.12+1.1-tem; PATH=$J/bin:$PATH JAVA_HOME=$J sbt --java-home $J -batch -Dsbt.server.autostart=false test
```

## Writing an injector plugin

The hook and its methods are described in the guide: [The hook](https://github.com/retronym/intellij-scala/blob/injector-hook-model/docs/ide-extensions/optimus-extension-guide.md#2-the-hook).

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

- **Never ask for a type while collecting members.** The injector runs while the members of a class are being computed. Calling `.type()` or `returnType` on a member there (or resolving a reference, which can need the same) may lead back to the members of the class or its companion that are still being computed; the IDE cuts that cycle and the type comes back wrong. In a test in the Scala plugin's repository (`SyntheticMembersInjectorLazinessTest`, not run here), an injector that did this for `@entity class Foo { val x = 1; def y = Foo.x; def z = Foo.y }` produced `Foo.z: PropertyInfo[Foo, Any]`. Work from source text and PSI structure and copy types as the text the user wrote. Where a signature depends on a type that is not written, inject a definition without a type annotation whose body derives it; the Optimus section shows the pattern.
- The injected text is resolved as if it were written in the class, so the class's type parameters are in scope and names should otherwise be written from `_root_`.
- The companion is a separate call. `injectFunctions` is called with the object (real or synthetic) and finds the annotated class through `fakeCompanionClassOrCompanionClass`.
- A parent added with `injectSupers` brings its abstract members. `Product` needs `canEqual`, `productArity` and `productElement` injected as well, otherwise every `@data` class is reported with "Class 'Foo' must either be declared abstract or implement abstract member 'canEqual(that: Any): Boolean' in 'scala.Equals'".
- The logic of the macro has to be written a second time. For `@data` that is the rule for which prefixes of the parameter list get an `apply` overload, and the `apply`, `optionSetters` options of the annotation.

## Limitations of the hook

The same gaps as the Optimus extension meets them: [The current workarounds and their cost](https://github.com/retronym/intellij-scala/blob/injector-hook-model/docs/ide-extensions/optimus-extension-guide.md#4-the-current-workarounds-and-their-cost).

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

## Optimus: a compiler plugin as the second subject

`@data` is a macro annotation on one class. The Optimus entity plugin ([optimus-cirrus](https://github.com/morganstanley/optimus-cirrus), project `entityplugin`) is a scalac plugin whose phase before namer rewrites every `@entity`, `@event` and `@embeddable` type and whose namer hook adds property descriptors to companions. [OptimusInjector](src/main/scala/demo/optimus/OptimusInjector.scala) models a subset of that with the same hook, and [src/test/cases/optimus](src/test/cases/optimus) checks it with the same kit:

```scala
import optimus.graph._
import optimus.platform._
import optimus.platform.storable._

@stored @entity class Animal(@key val name: String, @indexed val city: String, val legs: Int, weight: Double) {
  val sound: String = ""
  private[this] val hidden: Int = 0
}

object Use {
  val companion: KeyedEntityCompanionBase[Animal] = Animal
  val animal = /*<*/Animal.get("rex")/*>: Animal*/
  val name = /*<*/Animal.name/*>: UniqueIndexPropertyInfo[Animal, String]*/
  val found = /*<*/Animal.city.find("London")/*>: Iterable[Animal]*/
  val wrongKey = Animal.get(1) // error
  val noWeight = Animal.weight // error

  /*<*/Animal/*>. get, getOption, makeKey, name, city, legs, apply*/
}
```

### What the scalac side is for these cases

The Optimus artifacts are not on Maven Central (no `com.ms*` Optimus artifacts, no `entityplugin`), so:

- **The compiler plugin is the real one.** The build compiles `entityplugin` and the staging plugin it depends on from a local checkout of optimus-cirrus (`OPTIMUS_CIRRUS_HOME`, default `~/code/morganstanley/optimus-cirrus`; commit `ed0aab2e` here) for Scala 2.13.18. Two source files are left out or regenerated because they use profiler hooks that exist only in Morgan Stanley's scalac (`Profiler.scala`, and three lines of `PluginData.scala`).
- **The platform is stubs.** [optimus/stubs](optimus/stubs/src/main) has hand-written stand-ins for the annotations, `Entity`, `BusinessEvent`, the companion base traits, `PropertyInfoN`, the index descriptors and `PluginSupport`, with the real names and type parameters and none of the behaviour. They were written from reading the checkout, then extended until the plugin stopped failing on missing classes. A wrong stub signature would make both sides agree on something the real platform rejects.
- **scalac stops after typer** (`-Ystop-after:typer`). The plugin's later phases need far more of the platform than the stubs have. Everything the injector models is in place by the end of typer; errors that scalac or the plugin report later (refchecks, the plugin's own post-typer checks) are not compared.
- Without a checkout, `demo.optimus.plugin.classpath` is empty and the Optimus cases run against the IDE only.

### What the hook can express

"Expressible" means through the four methods of `SyntheticMembersInjector` as released. "Workaround" means the IDE ends up accepting what scalac accepts, by a route other than modelling what the compiler does.

| # | What the compiler plugin does | Hook | How, or what is missing | Case |
|---|---|---|---|---|
| 1 | Adds the parent `Entity`, `BusinessEvent` (and `ContainedEvent`), `Embeddable` | expressible | `injectSupers`. Injected parents always come last; the plugin puts `Entity` first for a trait. | `entity`, `event`, `embeddable` |
| 2 | Leaves `$info`, `dal$entityRef` and others abstract in `Entity` and `BusinessEvent`; a phase after typer reparents the class to an implementation | workaround | A second injected parent that implements them. The platform ships such traits for its own IDE extension (`intellij.only.DoNotUseIJCompileTimeEntityInjectedImplementation`, `...EventInjectedImplementation`). Without it the IDE reports the message quoted below. | every entity case |
| 3 | Creates a companion when none is written | expressible | `needsCompanionObject` | `entity`, `userCompanion` |
| 4 | Gives the companion the parent `EntityCompanionBase[T]`, `KeyedEntityCompanionBase[T]`, `EventCompanionBase[T]`, `EmbeddableCompanionBase`, `EmbeddableTraitCompanionBase` | expressible | `injectSupers` on the companion, written or synthetic. The demo uses the trait `KeyedEntityCompanionBase` where the plugin uses the class `KeyedEntityCompanionCls` for a synthesized companion. | `storedEntity`, `userCompanion`, `event`, `embeddable` |
| 5 | `apply` and `uniqueInstance` on the companion for each constructor, primary and auxiliary, with type parameters, all parameter lists and defaults | expressible | `injectFunctions`. Default values are written as `???`: only their presence matters. Not done: copying the constructor's access modifier. | `entity`, `genericEntity`, `auxiliaryConstructor` |
| 6 | A property descriptor on the companion for each `@node` member and each stored val (`PropertyInfoN`, `TwkPropertyInfoN`, `ReallyNontweakablePropertyInfo`, the index variants) | expressible | `injectMembers` on the companion. The descriptor's type contains the member's result type. Where that is written, the injected val declares its type. Where it is inferred (`@node def twice = x * 2`), the injected val has no declared type and a body that derives it from the member; see below. | `propertyInfos`, `storedEntity`, `inferredResultType` |
| 7 | For an `@entity object`, descriptors on the object itself, named `<member>_info` | expressible | `injectMembers` | `entityTraitAndObject` |
| 8 | For a nested entity, descriptors on the outermost companion named `I1_I2_<member>`, with forwarders on the nested companion | expressible; half done | The nested companion gets the descriptor directly, so `Outer.Inner.twice` works. The `Outer.Inner_twice` name is not implemented. | `nestedEntity` |
| 9 | `@key`: `makeKey`, `get`, `getOption`, `get$queued`, `getOption$queued` on the companion, one parameter per key component | expressible | `injectFunctions`. The plugin types each parameter as `this.<component>.PropType`; the injector writes the component's declared type. For `@key def k = (a, b)` it reads the component names from the body, as the plugin does. | `storedEntity`, `compoundKey`, `eventKey` |
| 10 | Index descriptors on the companion (`x$keyInfo`, or the name of a key or index def) and `$keyInfo` | expressible | `injectMembers` | `compoundKey` |
| 11 | `getTyped`, `getOptionTyped` for a generic keyed entity | expressible; not done | | |
| 12 | `@event`: public member `validTime: Instant` | expressible | `injectMembers`, written without `override`, because `injectMembers` discards members that have it | `event` |
| 13 | `@event`: appends `validTime: Instant = storeContext` to every constructor | workaround | The hook cannot change a written constructor. `injectFunctions` accepts a constructor, so the injector adds `def this(<same parameters>, validTime: Instant) = this(...)` beside it. `new E(a)`, `new E(a, n, t)` and `new E(a, validTime = t)` then resolve. The IDE has two constructors where scalac has one. | `event` |
| 14 | `@event`: `uniqueInstance` with the extra parameter, no `apply`, `projected` | expressible | `injectFunctions` | `event` |
| 15 | `@embeddable`: parent, companion, companion parent; no `apply` beyond the case class's own | expressible | | `embeddable` |
| 16 | `@async @givenAnyRuntimeEnv val x` outside an entity: replaced by a private lazy holder, `def x$queued` and `def x` | half | `x$queued` is added. Turning the written `val x` into a `def` is not expressible: the hook adds members and cannot replace one. The difference shows only where `x` is used as a stable path. | `asyncLazyVal` |
| 17 | Rewrites the type `A => B @node` to `NodeFunction1[A, B]` wherever it is written | not expressible | The hook adds members and parents to a type definition. It has no say over a type written in a signature. The platform's answer for its own extension is a trait of implicit conversions between the two forms (`intellij.only.DoNotUseIJNodeFunctionConversions`); how that trait gets into implicit scope is not in the open-source tree, and the demo does not use it. | `nodeFunctionType` |
| 18 | Makes `@key` and `@indexed` members `final`; clears `INTERFACE` on entity traits | not expressible | No hook for modifiers. Same as limitation 3 for `@data`. | |
| 19 | Reports its own errors, for example a tweakable node with type parameters, `@entity case class`, `@key` outside a stored entity | not expressible | The hook describes members. Errors need an annotator or inspection, which is a different extension point. | `pluginErrors` |
| 20 | Recognises annotations by name: bare `@entity`, or qualified with `optimus.platform` | expressible | The injector does the same, so here matching by name is the compiler's own behaviour and not a shortcut (compare limitation 4). | `notOptimus` |
| 21 | Does not promote plain constructor parameters to members | nothing to do | So the collision of limitation 1 does not arise for Optimus types. | `storedEntity` |
| 22 | `@node def f: T` keeps its signature; `f$queued`, `f$newNode`, node classes come after typer | nothing to do | Source code cannot refer to them. | `entity` |
| 23 | `@node(exposeArgTypes = true)`: inner trait `f$node` | expressible; not done | `injectInners` | |
| 24 | `@backed`: `backed$foo` and `foo_:=`; `@reified`, `@projected`, `@embeddable(projected = true)`: `foo$reified`, `foo$md` on the companion; events: `x$init` | expressible; not done | Fixed result types, same shape as rows 6 and 9 | |
| 25 | Rewrites `(new X { ... }): @entity` to a named local class; evaluates `if (cond: @staged)` at parse time | not expressible | Both change expressions, not type definitions. | |

The IDE's messages for the one-sided lines:

- Row 2, with the second parent left out: `Class 'Foo' must either be declared abstract or implement abstract member 'dal$entityRef: EntityReference' in 'optimus.platform.storable.Entity'`. Objects and companions are not reported for the abstract `info`.
- Row 8, `Outer.Inner_twice`: `Cannot resolve symbol Inner_twice`.
- Row 17, passing a `NodeFunction1[Int, String]` to `def run(f: Int => String @node)`: `Type mismatch, expected: Int => String, actual: NodeFunction1[Int, String]`.
- Row 19: scalac reports `Optimus: (21206) @node with generic type can't be tweakable`; the IDE reports nothing.

### A signature that depends on an inferred type

Row 6 needs the result type of a member that may not have one written. The injector must not ask the IDE for it (see "Writing an injector plugin"). It does not have to: the IDE types an injected definition without a type annotation from its body, when the definition is first used, not when it is injected. So the injector writes a body from which the type follows:

```scala
// for: @entity class Calc(val x: Int) { @node def twice = x * 2 }
val twice = {
  def info[R](member: Calc => R): _root_.optimus.graph.PropertyInfo0[Calc, R] = ???
  info((entity: Calc) => entity.twice)
}
```

Case `inferredResultType` checks this against scalac for defs with one and two parameter lists, vals, a stored val, an entity object, and members whose bodies go back through the companion (`@node def viaCompanion = Calc.twice`, and one more level). Members with a written type keep the declared form, which costs nothing to type and does not change when a body is edited.

A selection on an ascribed `???` works as the argument too (`info((??? : Calc).twice)`), with one trap for generated text: there must be a space before the colon. `???:` without it is one operator identifier, to the IDE and to scalac alike (`not found: value ???:`). The IDE gives a body with such an error the type `PropertyInfo0[Calc, Nothing]` and reports nothing, because errors in injected text are not shown anywhere. An earlier version of this injector generated `(_root_.scala.Predef.???: Calc)` and got exactly that.

What stands out against `@data`: most of what this plugin does before typer is additive on companions, which is what the hook is good at, including signatures that depend on inferred types. The gaps are the three places where the plugin changes something that was written (a constructor, a val, a type).

## With the extended hook

The extension point as released cannot change anything that was written, which is where every limitation above comes from. [PR 22 of retronym/intellij-scala](https://github.com/retronym/intellij-scala/pull/22) adds methods to `SyntheticMembersInjector` for that, and this branch uses them in both injectors. The sections above describe the released hook and are kept as written; this section says what changed.

### What the branch needs

A packaged Scala plugin built from the branch of [PR 22](https://github.com/retronym/intellij-scala/pull/22): the plugin directory that the Scala plugin's own build produces, the one that contains `lib/scalaCommunity.jar`. The hook is not in any released plugin, so there is nothing to download. The demo was last run against commit `4406ba586d` of that branch; an older snapshot lacks methods this branch calls and does not compile.

To build one, in a checkout of retronym/intellij-scala at the head of [PR 22](https://github.com/retronym/intellij-scala/pull/22) (branch `injector-hook-model`), with sbt on JDK 21 and the environment variable `JDK_17` naming a JDK 17:

```bash
sbt -batch packageArtifact
```

The packaged plugin is then `target/plugin/Scala` in that checkout. Remove `target/plugin` first when main sources changed since the last packaging. Use the directory where it is, or copy it elsewhere.

The build finds the snapshot in one of two ways:

- `scalaPluginDir` in [build.sbt](build.sbt) holds the path of the plugin directory. The committed value is `~/.ScalaPluginIU/injector-hook-builds/<commit>/Scala`; copy the packaged plugin there or change it.
- The environment variable `SCALA_PLUGIN_DIR` overrides it.

```bash
SCALA_PLUGIN_DIR=/path/to/Scala sbt test
```

The jars of the snapshot are compiled against, and the test IDE loads the plugin from the same directory. Setting `SCALA_PLUGIN_DIR` to the empty string selects the released plugin from the Marketplace, against which this branch does not compile; use `main` for that. Everything else is as on `main`: JDK 21, and for the scalac side of the Optimus cases a checkout of optimus-cirrus.

All suites pass against the snapshot.

### What the new methods are used for

| New method | `@data` | Optimus |
|---|---|---|
| `promotedParameters(source)` | plain constructor parameters are members | |
| `rewriteModifiers(owner, written)` | the class is final | a `@key` or `@indexed` def is final |
| `rewriteConstructorParameters(source)` | the constructor has no default arguments | the event constructor takes `validTime` |
| `sourceElement(source, injected)` | a setter stands for its parameter, `apply` for the constructor | a descriptor or key accessor stands for its member, a creation method for the constructor |
| `rewriteType(typeElement)` | | `A => B @node` is `NodeFunctionN` |
| `hiddenMembers(source)` | | `@async @givenAnyRuntimeEnv val x` is replaced by injected `def x` and `def x$queued` |
| `onTypeRequestedWhileCollecting` | the kit fails any test in which an injector asks for a type while members are collected | the same |
| `onReentered` | the kit fails any test in which an injector's answer leads to the same question again | the same |

### Limitations of the hook, released and extended

| | Limitation | Released hook | Extended hook | Pinned by |
|---|---|---|---|---|
| 1 | Parameter and injected member both in scope in the class body | three strategies, each wrong inside or outside the class | fixed by `promotedParameters` | `FieldStrategyTest`; cases `insideBody`, `implementsInherited`, `nestedClass`, `twoParameterLists` |
| 2 | No link from an injected member to the source | navigation ends at the class; usages of the parameter miss everything outside | field references resolve to the parameter; Go to Declaration on a setter leads to the parameter, on `Foo.apply(...)` and `Foo(...)` to the constructor; usages of the parameter include `foo.n`, `foo.withN` and the named arguments of `apply`, of the constructor and of the setter; Rename follows all of them. The navigation element of an injected member is its source element. Left: the setter keeps its name on Rename, see below | `DataClassCodeInsightTest` |
| 3 | The class is not final | no error on `class Sub extends Foo(1, "")` | fixed: `Illegal inheritance from final class 'Foo'` | case `isFinal`, `testClassIsFinal` |
| 4 | `@data` matched by simple name | choice of the injector | unchanged | case `unrelatedAnnotation` |
| 5 | Constructor keeps its default arguments | no error on `new Foo(s = "")` | fixed. `@since` keeps shorter argument lists valid; those are injected constructors | cases `applyHasNoDefaults`, `since` |

### What the hook can express for Optimus, released and extended

Rows not listed are unchanged from the table above (1 to 4, 15, 20 to 22 and 25). Rows 8, 11, 23 and 24 need nothing beyond the released hook; they were added on this branch because the check on injected text made them cheap to get right.

| | What the compiler plugin does | Released hook | Extended hook | Pinned by |
|---|---|---|---|---|
| 6, 7, 9, 10 | Descriptors and key accessors on the companion | expressible, navigation ends at the class | Go to Declaration leads to the member or parameter; usages of a `@key` parameter include `Animal.get`, `Animal.getOption` and `Animal.name` | `OptimusNavigationTest` |
| 5, 14 | `apply`, `uniqueInstance` | expressible, navigation ends at the class | Go to Declaration leads to the primary constructor | `OptimusNavigationTest` |
| 8 | Nested entity: descriptors on the outermost type named `I1_I2_<member>` | expressible; half done | done for entities nested in objects, any depth, classes and objects (`Outer.Mid_Leaf_size`, `Outer.Mid_Single_one_info`). Not for an entity nested in a class | case `nestedEntity` |
| 11 | `getTyped`, `getOptionTyped` for a generic keyed entity | expressible; not done | done, with `$queued` forms. scalac gives `Cell.getTyped$queued[Int]("x")` the type `NodeFuture[Cell[A]]` against the stubs, which no case asserts | case `genericKeyedEntity` |
| 6 | Descriptor types of a generic entity or generic node | wrong: named the type parameter, which is not in scope on the companion | the type parameter is `Any`, as in scalac: `ReallyNontweakablePropertyInfo[Cell[_], List[Any]]` | cases `genericKeyedEntity`, `genericNode` |
| 12 | `@event`: member `validTime` | expressible | unchanged; still an injected member, because the appended parameter is not a `val` | case `event` |
| 13 | `@event`: constructor takes `validTime` | workaround: a second, injected constructor | expressible with `rewriteConstructorParameters`; one constructor, too many or wrongly typed arguments are errors on both sides | case `event` |
| 16 | `@async @givenAnyRuntimeEnv val` outside an entity | half: `x$queued` added, `x` stays a stable val | expressible with `hiddenMembers`; `s.config.type` is an error on both sides | case `asyncLazyVal` |
| 17 | `A => B @node` is `NodeFunctionN` | not expressible | expressible with `rewriteType`: arities 0 to 2, qualified annotation, `Function1[A, B @node]`, as parameter, result, val, var, alias, type argument, tuple component, class parameter, curried, parameter of a function type, with a type parameter | cases `nodeFunctionType`, `nodeFunctionTypePositions` |
| 18 | `@key` and `@indexed` members are final | not expressible | expressible with `rewriteModifiers` for defs: `Method 'size' cannot override final member`. See "Final key members" for vals and for the scalac side | case `finalKey` |
| 19 | The compiler plugin's own errors | not expressible | unchanged | cases `pluginErrors`, `eventAuxiliaryConstructor` |
| 23 | `@node(exposeArgTypes = true)`: inner trait `f$node` | expressible; not done | done with `injectInners`: `Calc#scaled$node` has `entity` and one member per argument | case `exposeArgTypes` |
| 24 | `@reified`: `foo$reified` on the companion | expressible; not done | done | case `reified` |
| 24 | `@backed`: `backed$foo`, `foo_:=`; `@projected`: `foo$md`; events: `x$init` | expressible; not done | not done. The members have fixed types and would be a line each; the scalac side needs stubs of the tweak DSL (`Tweaks`, `:=`) and of `MemberDescriptor`, which were not written | |

### What still disagrees with scalac

#### What is left, and what would remove it

| Where | Disagreement | What would remove it |
|---|---|---|
| `testRenameOfAParameter` (passing; setter keeps `withN`) | scalac then wants `withCount` | a hook change that lets an injector say a member's name is derived from the source element's, or a rename participant in the demo plugin |
| case `unrelatedAnnotation`, `scalac-only-error` | `@data` from another package is taken for the data-class annotation | nothing in the hook: the injector could compare the file's imports, or resolve the annotation, which risks re-entry |
| case `finalKey`, `ide-only-error` | the IDE reports the override of a final `@key` member, scalac does so only in refchecks | a scalac run past typer, which needs stubs for what the plugin's later phases look up |
| cases `pluginErrors`, `eventAuxiliaryConstructor`, `scalac-only-error` | errors that the compiler plugin reports itself | an annotator in the demo plugin; the hook adds members and reports nothing |

#### Rename of a constructor parameter

Renaming `n` to `count` in `@data class Foo(n: Int, s: String)` renames the parameter, its uses as a field, and the named arguments of `Foo(n = ...)`, `new Foo(n = ...)` and `foo.withN(n = ...)`. `foo.withN` keeps its name; scalac then wants `withCount`, and nothing tells the IDE that the setter's name is derived from the parameter's. Pinned by `testRenameOfAParameter`.

#### Final key members

```scala
@stored @entity class Animal(@key val name: String, val legs: Int) { @indexed def size: Int = legs }
@stored @entity class Dog(n: String) extends Animal(n, 4) { override def size: Int = 0 }
```

IDE: `Method 'size' cannot override final member`. scalac reports `cannot override final member: final def size: Int` in refchecks. The cases stop after typer, because the phases of the entity plugin after typer need far more of the platform than the stubs have, so the case marks the line `ide-only-error`. The scalac message was obtained by hand with those phases skipped.

For a `@key val` or `@indexed val` the same pipeline reports nothing when a subclass overrides it, although the plugin sets `FINAL` on it in its `adjustast` phase. The injector therefore leaves vals alone. This is unverified against a full platform.

#### Unchanged

- The compiler plugin's own errors (row 19): `@node(tweak = true) def generic[A](a: A): Int = 0` in an entity gives `Optimus: (21206) @node with generic type can't be tweakable` from scalac and nothing in the IDE. Case `pluginErrors`.
- Errors in injected text are not shown anywhere in the IDE. The kit now checks injected text itself, see below.
- The message for too many constructor arguments names the written signature, not the rewritten one.

### Checks on injected text

The annotator runs on files, and injected text is in none, so the IDE shows no error for a mistake in it. On a case file the kit takes every type definition and its companion, written or created by `needsCompanionObject`, and fails the case on anything that `InjectedTextProblems.in(source)` returns: the errors of the plugin's annotator over `syntheticMethods`, `syntheticMembers` and `syntheticTypeDefinitions`, each with the injector, the member, the range and the message. That covers unresolved references, type mismatches and wrong argument lists. [InjectorViolationCheckTest](src/test/scala/testkit/InjectorViolationCheckTest.scala) shows what is reported for `val typo = (???: Int).toString`, `val unknown: Missing = ???`, `val mismatch: Int = ""`, `def arity = fine.substring()` and an injected `trait Inner { def broken: Missing }`, and that `val fine = (??? : Int).toString` is not.

One check of the kit's own remains: a member without a written type whose type is `Nothing`, such as `val unfinished = ???`. That is not an error to the annotator, and callers of such a member get `Nothing`. It reports nothing for the demo's injectors.

Before the plugin had the entry point, the kit's search for unresolved references found a mistake in the Optimus injector: the descriptor of `@node def generic[A](a: A): Int` was given the type `PropertyInfo1[Generic, A, Int]`, where `A` is not in scope. scalac has `PropertyInfo1[Generic, Any, Int]`, and `List[Any]` for a parameter of type `List[A]`; the injector now does the same (case `genericNode`).

The annotator found no further mistake in the demo's injectors, and the kit filters none of its messages. `testModifiersAndConstructorsThatScalacAcceptAreNotReported` covers injected `override def`, `final def` and an auxiliary constructor in a class that is not at the top of its file; `testFunctionAndTupleTypesSeeMembersOfTheClass` covers `C => Int` and `(C, A)` over a nested class and a type alias of the class injected into. Both were wrong in snapshot `6bf6f67379`.

Not covered by the entry point: the texts of `rewriteType`, `rewriteModifiers` and `rewriteConstructorParameters`.

### What went wrong on the way

- **A syntactic-looking question that is not syntactic.** With `hiddenMembers` implemented, three Optimus cases failed with `StackOverflowError`. The injector called `ScParameter.isDefaultParam` on a method parameter. For a method parameter that looks at the overridden method, which needs the signatures of the class, which now ask `hiddenMembers`, which asked `isDefaultParam` again:

  ```text
  OptimusInjector.hiddenMembers
  SyntheticMembersInjector$.hiddenMemberNames
  ScTemplateDefinition.membersWithSynthetic
  TermsCollector.relevantMembers ... MixinNodes.build ... TypeDefinitionMembers.getSignatures
  ScFunctionImpl.superMethod
  ScParameter.getSuperParameter
  ScParameter.calcIsDefaultParam
  ScParameter.isDefaultParam
  OptimusInjector.parameter
  OptimusInjector.hiddenMembers
  ```

  The released hook does not have this path, because none of its methods is asked while the signatures of the same class are computed. The injector now uses `getActualDefaultExpression`. Since snapshot `dec9296825` the inner question gets the answer of an injector that does nothing, and `onReentered` reports it; the kit fails the test.
- **A stale library jar.** The test IDE keeps indexes between runs and served the old content of the stubs jar after it was rebuilt in place, so the IDE and scalac disagreed about the stubs themselves. The build now gives the IDE a copy of the jar named after its content.
- **The `Nothing` in the lazily typed descriptor** was a missing space in generated text, described in "A signature that depends on an inferred type".
- **An event with an auxiliary constructor does not compile** with the entity plugin against the stubs (`validTime is already defined as value validTime`), so the injector does nothing for auxiliary constructors of events.

## What was not verified

- The plugin was only exercised through the headless tests. It was not installed in a running IDE, so what the editor does on Ctrl-click or Rename is inferred from the resolve and reference-search results above.
- Scala 2.13 only. Macro annotations do not exist in Scala 3.
- `SyntheticMembersInjector.injectMembers` drops any injected member that has the `override` modifier (read in the Scala plugin's source, not exercised here).
- `@data(cachedHashCode = true)`, `settersCallApply`, and the secondary constructors that `@since` generates are not modelled. `injectFunctions` does accept a constructor (the Optimus injector uses that for events), so they could be added; that would not remove the defaults.
- Optimus: the platform side of the scalac comparison is stubs, and scalac stops after typer; see that section. Generic entities are covered for `apply` and `uniqueInstance` only. The real, closed-source IDE extension for Optimus was not available, so nothing here says what it does beyond the three `intellij.only` traits in the open-source tree.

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
| Optimus entity plugin | sources of `entityplugin`, `stagingplugin`, `alarms`, `spray_json`, `scala_compat` in a checkout of `github.com/morganstanley/optimus-cirrus` | not published; a local checkout | 2 MB and 1.3 MB as jars | only for the scalac side of the Optimus cases |
| libraries the entity plugin needs | `com.typesafe:config:1.4.3`, `org.scala-lang.modules:scala-collection-compat_2.13:2.12.0`, `scala-parallel-collections_2.13:1.0.4` | Maven Central | about 2 MB | with the plugin |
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

The build adds its own:

```text
-DNO_FS_ROOTS_ACCESS_CHECK=true       lets the fixture read the JDK and the library jars, which are outside the test project
-Ddemo.cases=<project>/src/test/cases
-Ddemo.library.classpath=...          scala-library and data-class: the classpath of a test case, for the IDE and for scalac
-Ddemo.scalac.classpath=...           scala-compiler and testkit.ScalacDriver
-Ddemo.optimus.library.classpath=...  scala-library and the Optimus stubs
-Ddemo.optimus.plugin.classpath=...   the entity plugin and what it needs; empty without a checkout
-Ddemo.optimus.staging.classpath=...  its staging half, which must also be on the compilation classpath
```

## License

Apache License 2.0, see [LICENSE](LICENSE).
