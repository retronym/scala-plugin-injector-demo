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

  private val InjectedVal = "injected ScReferencePattern n"
  private val Parameter   = "constructor parameter n"

  def testResolveOutside(): Unit =
    assertEquals(Seq(InjectedVal), targetsAtCaret(Header + s"object Use { val foo: Foo = ???; foo.${Caret}n }"))

  // -- known limitations --------------------------------------------------------------------------
  //
  // Each of these asserts what the IDE does today, which is not what scalac does. The comment says what
  // the right answer would be.

  /** Should be one target. The parameter and the member injected for it are both in scope in the body. */
  def testKnownLimitation_bareReferenceInBodyHasTwoTargets(): Unit =
    assertEquals(Seq(Parameter, InjectedVal), targetsAtCaret(
      s"""import dataclass.data
         |@data class Foo(n: Int, s: String) { def m = ${Caret}n }
         |"""))

  def testKnownLimitation_thisQualifiedReferenceInBodyHasTwoTargets(): Unit =
    assertEquals(Seq(Parameter, InjectedVal), targetsAtCaret(
      s"""import dataclass.data
         |@data class Foo(n: Int, s: String) { def m = this.${Caret}n }
         |"""))

  def testKnownLimitation_otherInstanceReferenceInBodyHasTwoTargets(): Unit =
    assertEquals(Seq(Parameter, InjectedVal), targetsAtCaret(
      s"""import dataclass.data
         |@data class Foo(n: Int, s: String) { def m(other: Foo) = other.${Caret}n }
         |"""))

  def testKnownLimitation_referenceInNestedClassHasTwoTargets(): Unit =
    assertEquals(Seq(Parameter, InjectedVal), targetsAtCaret(
      s"""import dataclass.data
         |@data class Foo(n: Int, s: String) { class Inner { def m = ${Caret}n } }
         |"""))

  /** Should be `Int`. With two targets the reference has no type. */
  def testKnownLimitation_bareReferenceInBodyHasNoType(): Unit =
    assertEquals("<no type>", typeOfSelection(
      """import dataclass.data
        |@data class Foo(n: Int, s: String) { def m = <selection>n</selection> }
        |"""))

  /** Should offer each field once. */
  def testKnownLimitation_completionInBodyOffersEachFieldTwice(): Unit = {
    val names = completionsAt(
      s"""import dataclass.data
         |@data class Foo(count: Int, s: String) { def m = this.$Caret }
         |""")
    assertEquals(
      Seq("count", "count", "s", "s", "withCount", "withS"),
      names.filter(Set("count", "s", "withCount", "withS", "copy")).sorted)
  }

  /**
   * Should be the constructor parameter `n`. The reference from outside resolves to the injected member,
   * which is not in the file; the hook has no way to say that the member is the parameter.
   */
  def testKnownLimitation_fieldReferenceFromOutsideDoesNotLeadToTheParameter(): Unit = {
    val reference = referenceAtCaret(Header + s"object Use { val foo: Foo = ???; foo.${Caret}n }")
    val target    = reference.resolve()
    assertEquals(InjectedVal, describe(target))
    assertEquals(s"not in a file: $InjectedVal", describeNavigation(target.getNavigationElement))
  }

  private def describeNavigation(element: PsiElement): String = element match {
    case named: PsiNamedElement if element.isPhysical =>
      s"${named.getClass.getSimpleName.stripSuffix("Impl")} ${named.getName} at offset ${element.getTextOffset} of ${element.getContainingFile.getName}"
    case _ => s"not in a file: ${describe(element)}"
  }

  /**
   * Should find all five: three in the body, `foo.n` and the named argument of `Foo(n = 1, ...)`.
   * Find Usages and Rename on the parameter therefore miss every use of the field from outside the class.
   */
  def testKnownLimitation_usagesOfTheParameterMissUsesFromOutside(): Unit = {
    configure(
      s"""import dataclass.data
         |@data class Foo(${Caret}n: Int, s: String) {
         |  def bare = n
         |  def viaThis = this.n
         |  def viaOther(other: Foo) = other.n
         |}
         |object Use { val foo: Foo = ???; foo.n; Foo(n = 1, s = "") }
         |""")
    val parameter = PsiTreeUtil.getParentOfType(
      myFixture.getFile.findElementAt(myFixture.getCaretOffset), classOf[ScClassParameter], false)
    val usages = ReferencesSearch.search(parameter).findAll().asScala.toSeq
      .sortBy(_.getElement.getTextOffset)
      .map(_.getElement.getParent.getText)
    assertEquals(Seq("def bare = n", "def viaThis = this.n", "def viaOther(other: Foo) = other.n"), usages)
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
