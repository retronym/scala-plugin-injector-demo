package testkit

import com.intellij.openapi.application.ApplicationManager
import demo.dataclass.DataClassCases
import org.jetbrains.plugins.scala.lang.psi.api.statements.ScFunction
import org.jetbrains.plugins.scala.lang.psi.api.toplevel.typedef.ScTypeDefinition
import org.jetbrains.plugins.scala.lang.psi.impl.toplevel.typedef.SyntheticMembersInjector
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
      else Seq("val typo = (???: Int).toString", "val fine = (??? : Int).toString", "val unknown: Missing = ???")
  }

  def testMistakesInInjectedTextAreReported(): Unit = {
    register(new InjectsMistakes)
    assertEquals(Seq.empty, errorsIn("class Asked\nobject Use { val s = new Asked().fine }\n"))
    assertEquals(
      """injected into class Asked: `val typo = (???: Int).toString`: `???:` does not resolve
        |injected into class Asked: `val typo = (???: Int).toString`: has no type
        |injected into class Asked: `val unknown: Missing = ???`: `Missing` does not resolve
        |injected into class Asked: `val unknown: Missing = ???`: has no type""".stripMargin,
      injectedTextProblems().mkString("\n"))
  }
}
