package testkit

import com.intellij.openapi.application.ApplicationManager
import demo.dataclass.DataClassCases
import org.jetbrains.plugins.scala.lang.psi.api.statements.{ScFunction, ScValue}
import org.jetbrains.plugins.scala.lang.psi.api.toplevel.typedef.ScTypeDefinition
import org.jetbrains.plugins.scala.lang.psi.impl.toplevel.typedef.SyntheticMembersInjector
import com.intellij.psi.util.PsiTreeUtil
import scala.jdk.CollectionConverters._
import org.junit.Assert._

/** The checks in `ScalaFixtureTestCase.tearDown` have to notice an injector that does what they forbid. */
class InjectorViolationCheckTest extends ScalaFixtureTestCase(DataClassCases.Config) {

  private def register(injector: SyntheticMembersInjector): Unit =
    ApplicationManager.getApplication.getExtensionArea
      .getExtensionPoint(SyntheticMembersInjector.EP_NAME)
      .registerExtension(injector, getTestRootDisposable)

  private final class AsksForTypes extends SyntheticMembersInjector {
    override def injectFunctions(source: ScTypeDefinition): Seq[String] =
      if (source.name != "Asked") Nil
      else source.functions.map(f => s"def ${f.name}Twice: ${f.returnType.fold(_ => "Any", _.canonicalText)} = ???")
  }

  def testAnInjectorThatAsksForATypeIsReported(): Unit = {
    register(new AsksForTypes)
    assertEquals(Seq.empty, errorsIn("class Asked { def one = 1 }\nobject Use { val two: Int = new Asked().oneTwice }\n"))
    val found = takeInjectorViolations()
    assertTrue(found.toString, found.exists(_.startsWith("AsksForTypes asked for the type of")))
  }

  /**
   * `isDefaultParam` of a method parameter looks at the overridden method, which needs the members of the class,
   * which asks `hiddenMembers` again. Without the guard in the Scala plugin this was a `StackOverflowError`.
   */
  private final class AsksItselfAgain extends SyntheticMembersInjector {
    override def hiddenMembers(source: ScTypeDefinition): Set[String] =
      if (source.name != "Asked") Set.empty
      else source.extendsBlock.members.collect {
        case f: ScFunction if f.parameters.exists(_.isDefaultParam) => f.name + "$hidden"
      }.toSet
  }

  def testAnInjectorWhoseAnswerLeadsToTheSameQuestionIsReported(): Unit = {
    register(new AsksItselfAgain)
    assertEquals(Seq.empty, errorsIn("class Asked { def one(a: Int) = a }\nobject Use { val two: Int = new Asked().one(1) }\n"))
    val found = takeInjectorViolations()
    assertEquals(Seq("AsksItselfAgain.hiddenMembers for `class Asked { def one(a: Int) = a }` led to the same question again"), found)
  }

  /** `???:` without a space is one identifier, which is how a real mistake of this kind went unnoticed. */
  private final class InjectsMistakes extends SyntheticMembersInjector {
    override def injectMembers(source: ScTypeDefinition): Seq[String] =
      if (source.name != "Asked") Nil
      else Seq(
        "val typo = (???: Int).toString",
        "val fine = (??? : Int).toString",
        "val unknown: Missing = ???",
        "val mismatch: Int = \"\"",
        "def arity = fine.substring()",
        "val unfinished = ???")
    override def injectInners(source: ScTypeDefinition): Seq[String] =
      if (source.name != "Asked") Nil else Seq("trait Inner { def broken: Missing }")
  }

  def testMistakesInInjectedTextAreReported(): Unit = {
    register(new InjectsMistakes)
    assertEquals(Seq.empty, errorsIn("class Asked\nobject Use { val s = new Asked().fine }\n"))
    assertEquals(
      """InjectsMistakes: Cannot resolve symbol ???: at `???:` in `val typo = (???: Int).toString`
        |InjectsMistakes: Cannot resolve symbol Missing at `Missing` in `val unknown: Missing = ???`
        |InjectsMistakes: Expression of type String doesn't conform to expected type Int at `""` in `val mismatch: Int = ""`
        |InjectsMistakes: Cannot resolve overloaded method 'substring' at `substring` in `def arity = fine.substring()`
        |InjectsMistakes: Cannot resolve symbol Missing at `Missing` in `trait Inner { def broken: Missing }`
        |injected into Asked: `val unfinished = ???`: its type is Nothing and none is written""".stripMargin,
      injectedTextProblems().mkString("\n"))
  }

  /** Text that scalac accepts when written in the class. */
  private final class InjectsValidText extends SyntheticMembersInjector {
    override def injectFunctions(source: ScTypeDefinition): Seq[String] =
      if (source.name != "Asked") Nil
      else Seq(
        "override def toString: String = \"\"",
        "final def one: Int = 1",
        "def this(a: Int) = this(a, 0)")
  }

  def testKnownLimitation_annotatorChecksThatDependOnWhereAMemberIsWritten(): Unit = {
    register(new InjectsValidText)
    assertEquals(Seq.empty, errorsIn("object Use { val s = new Asked(1).one }\nclass Asked(a: Int, b: Int)\n"))
    val asked = PsiTreeUtil.findChildrenOfType(myFixture.getFile, classOf[ScTypeDefinition]).asScala.find(_.name == "Asked").get
    assertEquals(
      """InjectsValidText: 'override' modifier is not allowed here at `override` in `override def toString: String = ""`
        |InjectsValidText: 'final' modifier is not allowed here at `final` in `final def one: Int = 1`
        |InjectsValidText: Called constructor's definition must precede calling constructor's definition at `this` in `def this(a: Int) = this(a, 0)`""".stripMargin,
      unfilteredInjectedTextProblems(asked).mkString("\n"))
    assertEquals(Seq.empty, injectedTextProblems())
  }

  private final class NamesMembersOfTheClass extends SyntheticMembersInjector {
    override def injectMembers(source: ScTypeDefinition): Seq[String] =
      if (source.name != "Asked") Nil
      else Seq(
        "val local = { val c: C = null; c }",
        "val applied: Function1[C, Int] = null",
        "val function: C => Int = null",
        "val tuple: (C, A) = null",
        "val qualified: Asked.C => Int = null")
  }

  /** scalac gives `function` the type `Asked.C => Int` and `tuple` the type `(Asked.C, String)`. */
  def testKnownLimitation_functionAndTupleTypesLoseMembersOfTheClass(): Unit = {
    register(new NamesMembersOfTheClass)
    assertEquals(Seq.empty, errorsIn("object Asked { type A = String; class C }\n"))
    val asked = PsiTreeUtil.findChildrenOfType(myFixture.getFile, classOf[ScTypeDefinition]).asScala.find(_.name == "Asked").get
    val types = asked.syntheticMembers.collect { case v: ScValue => s"${v.declaredNames.head}: ${v.`type`().map(_.canonicalText).getOrElse("?")}" }
    assertEquals(
      """local: Asked.C
        |applied: Asked.C => Int
        |function: Any => Int
        |tuple: (Any, Any)
        |qualified: Asked.C => Int""".stripMargin,
      types.mkString("\n"))
    assertEquals(Seq.empty, injectedTextProblems())
  }
}
