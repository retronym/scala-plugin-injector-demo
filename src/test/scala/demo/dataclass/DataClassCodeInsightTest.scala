package demo.dataclass

import com.intellij.psi.search.searches.ReferencesSearch
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.psi.{PsiElement, PsiNamedElement}
import org.jetbrains.plugins.scala.lang.psi.api.base.ScReference
import org.jetbrains.plugins.scala.lang.psi.api.statements.params.ScClassParameter
import org.jetbrains.plugins.scala.lang.psi.api.toplevel.typedef.ScClass
import org.junit.Assert._

import scala.jdk.CollectionConverters._

/**
 * What the case files cannot say with a marker: which element a reference resolves to, where navigation
 * leads and what a reference search finds.
 */
class DataClassCodeInsightTest extends testkit.ScalaFixtureTestCase(DataClassCases.Config) {

  private val Header =
    """import dataclass.data
      |
      |@data class Foo(n: Int, s: String)
      |"""

  // -- what a reference to a field resolves to ---------------------------------------------------

  private def referenceAtCaret(text: String): ScReference = {
    configure(text)
    val reference = PsiTreeUtil.getParentOfType(
      myFixture.getFile.findElementAt(myFixture.getCaretOffset), classOf[ScReference], false)
    assertNotNull("no reference at the caret", reference)
    reference
  }

  private def describe(element: PsiElement): String = element match {
    case null                => "<unresolved>"
    case p: ScClassParameter => s"constructor parameter ${p.name}"
    case named: PsiNamedElement =>
      val kind = if (named.isPhysical) "" else "injected "
      s"$kind${named.getClass.getSimpleName.stripSuffix("Impl")} ${named.getName}"
    case other => other.getClass.getSimpleName
  }

  private def targetsAtCaret(text: String): Seq[String] =
    referenceAtCaret(text).multiResolveScala(false).toSeq.map(r => describe(r.element)).sorted

  private val Parameter = "constructor parameter n"

  // With `promotedParameters` the parameter is the member, so every reference to the field has the parameter as
  // its one target, inside the class and outside.

  def testResolveOutside(): Unit =
    assertEquals(Seq(Parameter), targetsAtCaret(Header + s"object Use { val foo: Foo = ???; foo.${Caret}n }"))

  def testBareReferenceInBody(): Unit =
    assertEquals(Seq(Parameter), targetsAtCaret(
      s"""import dataclass.data
         |@data class Foo(n: Int, s: String) { def m = ${Caret}n }
         |"""))

  def testThisQualifiedReferenceInBody(): Unit =
    assertEquals(Seq(Parameter), targetsAtCaret(
      s"""import dataclass.data
         |@data class Foo(n: Int, s: String) { def m = this.${Caret}n }
         |"""))

  def testOtherInstanceReferenceInBody(): Unit =
    assertEquals(Seq(Parameter), targetsAtCaret(
      s"""import dataclass.data
         |@data class Foo(n: Int, s: String) { def m(other: Foo) = other.${Caret}n }
         |"""))

  def testReferenceInNestedClass(): Unit =
    assertEquals(Seq(Parameter), targetsAtCaret(
      s"""import dataclass.data
         |@data class Foo(n: Int, s: String) { class Inner { def m = ${Caret}n } }
         |"""))

  def testBareReferenceInBodyHasType(): Unit =
    assertEquals("Int", typeOfSelection(
      """import dataclass.data
        |@data class Foo(n: Int, s: String) { def m = <selection>n</selection> }
        |"""))

  def testCompletionInBodyOffersEachFieldOnce(): Unit = {
    val names = completionsAt(
      s"""import dataclass.data
         |@data class Foo(count: Int, s: String) { def m = this.$Caret }
         |""")
    assertEquals(
      Seq("count", "s", "withCount", "withS"),
      names.filter(Set("count", "s", "withCount", "withS", "copy")).sorted)
  }

  def testFieldReferenceFromOutsideLeadsToTheParameter(): Unit = {
    val reference = referenceAtCaret(Header + s"object Use { val foo: Foo = ???; foo.${Caret}n }")
    val target    = reference.resolve()
    assertEquals(Parameter, describe(target))
    assertTrue(describeNavigation(target.getNavigationElement), target.getNavigationElement.isPhysical)
  }

  private def describeNavigation(element: PsiElement): String = element match {
    case named: PsiNamedElement if element.isPhysical =>
      s"${named.getClass.getSimpleName.stripSuffix("Impl")} ${named.getName} at offset ${element.getTextOffset} of ${element.getContainingFile.getName}"
    case _ => s"not in a file: ${describe(element)}"
  }

  // -- known limitations --------------------------------------------------------------------------
  //
  // Each of these asserts what the IDE does today, which is not what scalac does. The comment says what
  // the right answer would be.

  /**
   * Should find all five: three in the body, `foo.n` and the named argument of `Foo(n = 1, ...)`.
   * The named argument is missed: it refers to the parameter of the injected `apply`, and the hook has no way
   * to say that this parameter is the constructor's. Rename on the field leaves such arguments behind.
   */
  def testKnownLimitation_usagesOfTheParameterMissNamedArgumentsOfInjectedApply(): Unit = {
    configure(
      s"""import dataclass.data
         |@data class Foo(${Caret}n: Int, s: String) {
         |  def bare = n
         |  def viaThis = this.n
         |  def viaOther(other: Foo) = other.n
         |}
         |object Use {
         |  val foo: Foo = ???
         |  val field = foo.n
         |  val made = Foo(n = 1, s = "")
         |}
         |""")
    val parameter = PsiTreeUtil.getParentOfType(
      myFixture.getFile.findElementAt(myFixture.getCaretOffset), classOf[ScClassParameter], false)
    val usages = ReferencesSearch.search(parameter).findAll().asScala.toSeq
      .sortBy(_.getElement.getTextOffset)
      .map(_.getElement.getParent.getText)
    assertEquals(
      Seq("def bare = n", "def viaThis = this.n", "def viaOther(other: Foo) = other.n", "val field = foo.n"),
      usages)
  }

  /** Should be final. Parents can be injected, modifiers cannot. */
  def testKnownLimitation_classIsNotFinal(): Unit = {
    configure(Header)
    val foo = PsiTreeUtil.findChildOfType(myFixture.getFile, classOf[ScClass])
    assertFalse(foo.hasModifierPropertyScala("final"))
    assertEquals(
      Seq("_root_.scala.Product", "scala.Serializable", "_root_.java.lang.Object"),
      foo.extendsBlock.superTypes.map(_.canonicalText))
  }
}
