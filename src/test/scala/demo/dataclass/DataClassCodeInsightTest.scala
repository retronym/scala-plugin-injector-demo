package demo.dataclass

import com.intellij.codeInsight.navigation.actions.GotoDeclarationAction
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

  /** Where Go to Declaration leads. */
  private def declarationsAtCaret(text: String): Seq[String] = {
    configure(text)
    GotoDeclarationAction.findAllTargetElements(getProject, myFixture.getEditor, myFixture.getCaretOffset)
      .toSeq.map(e => describe(e.getNavigationElement)).sorted
  }

  private val Parameter = "constructor parameter n"

  // With `promotedParameters` the parameter is the member, so every reference to the field has the parameter as
  // its one target, inside the class and outside.

  def testResolveOutside(): Unit =
    assertEquals(Seq(Parameter), targetsAtCaret(Header + s"object Use { val foo: Foo = ???; foo.${Caret}n }"))

  /**
   * Should be one target. With `rewriteConstructorParameters` the class body sees the written parameter and
   * the rewritten one.
   */
  def testKnownLimitation_bareReferenceInBodyHasTwoTargets(): Unit =
    assertEquals(Seq(Parameter, Parameter), targetsAtCaret(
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

  def testKnownLimitation_referenceInNestedClassHasTwoTargets(): Unit =
    assertEquals(Seq(Parameter, Parameter), targetsAtCaret(
      s"""import dataclass.data
         |@data class Foo(n: Int, s: String) { class Inner { def m = ${Caret}n } }
         |"""))

  /** Should be `Int`. */
  def testKnownLimitation_bareReferenceInBodyHasNoType(): Unit =
    assertEquals("<no type>", typeOfSelection(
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
   * Should find all six: three in the body, `foo.n`, the named argument of `Foo(n = 1, ...)` and, because the
   * setter is linked to the parameter with `sourceElement`, `foo.withN`.
   * The named argument is missed: it refers to the parameter of the injected `apply`, and `sourceElement` links
   * members, not their parameters. Rename on the field leaves such arguments behind.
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
         |  val set = foo.withN(2)
         |}
         |""")
    val parameter = PsiTreeUtil.getParentOfType(
      myFixture.getFile.findElementAt(myFixture.getCaretOffset), classOf[ScClassParameter], false)
    val usages = ReferencesSearch.search(parameter).findAll().asScala.toSeq
      .sortBy(_.getElement.getTextOffset)
      .map(_.getElement.getParent.getText)
    assertEquals(
      Seq("def bare = n", "def viaThis = this.n", "def viaOther(other: Foo) = other.n", "val field = foo.n", "foo.withN(2)"),
      usages)
  }

  def testSetterLeadsToTheParameter(): Unit = {
    assertEquals(Seq(Parameter), declarationsAtCaret(Header + s"object Use { val foo: Foo = ???; foo.with${Caret}N(1) }"))
  }

  def testApplyLeadsToTheConstructor(): Unit =
    assertEquals(Seq("ScPrimaryConstructor Foo"), declarationsAtCaret(Header + s"object Use { val foo = Foo.app${Caret}ly(1, \"\") }"))

  /** Should be the constructor as well: `Foo(...)` without `.apply` leads to the class, the link of `apply` is not used. */
  def testKnownLimitation_applyWithoutItsNameLeadsToTheClass(): Unit =
    assertEquals(Seq("ScClass Foo"), declarationsAtCaret(Header + s"object Use { val foo = ${Caret}Foo(1, \"\") }"))

  def testClassIsFinal(): Unit = {
    configure(Header)
    val foo = PsiTreeUtil.findChildOfType(myFixture.getFile, classOf[ScClass])
    assertTrue(foo.hasModifierPropertyScala("final"))
    assertEquals(
      Seq("_root_.scala.Product", "scala.Serializable", "_root_.java.lang.Object"),
      foo.extendsBlock.superTypes.map(_.canonicalText))
  }
}
