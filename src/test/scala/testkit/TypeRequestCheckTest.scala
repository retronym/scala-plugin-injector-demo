package testkit

import com.intellij.openapi.application.ApplicationManager
import demo.dataclass.DataClassCases
import org.jetbrains.plugins.scala.lang.psi.api.toplevel.typedef.ScTypeDefinition
import org.jetbrains.plugins.scala.lang.psi.impl.toplevel.typedef.SyntheticMembersInjector
import org.junit.Assert._

/** The check in `ScalaFixtureTestCase.tearDown` has to notice an injector that does what it forbids. */
class TypeRequestCheckTest extends ScalaFixtureTestCase(DataClassCases.Config) {

  private final class AsksForTypes extends SyntheticMembersInjector {
    override def injectFunctions(source: ScTypeDefinition): Seq[String] =
      if (source.name != "Asked") Nil
      else source.functions.map(f => s"def ${f.name}Twice: ${f.returnType.fold(_ => "Any", _.canonicalText)} = ???")
  }

  def testAnInjectorThatAsksForATypeIsReported(): Unit = {
    ApplicationManager.getApplication.getExtensionArea
      .getExtensionPoint(SyntheticMembersInjector.EP_NAME)
      .registerExtension(new AsksForTypes, getTestRootDisposable)
    assertEquals(Seq.empty, errorsIn("class Asked { def one = 1 }\nobject Use { val two: Int = new Asked().oneTwice }\n"))
    val requests = takeTypeRequests()
    assertTrue(requests.toString, requests.exists(r => r.startsWith("AsksForTypes asked for the type of")))
  }
}
