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

  // -- usages and navigation ---------------------------------------------------------------------

  /**
   * Three in the body, `foo.n`, the named argument of the injected `apply`, and `foo.withN`, because the setter
   * is linked to the parameter with `sourceElement`.
   */
  def testUsagesOfTheParameter(): Unit = {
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
      Seq("def bare = n", "def viaThis = this.n", "def viaOther(other: Foo) = other.n", "val field = foo.n", "n = 1", "foo.withN(2)"),
      usages)
  }

  def testSetterLeadsToTheParameter(): Unit = {
    assertEquals(Seq(Parameter), declarationsAtCaret(Header + s"object Use { val foo: Foo = ???; foo.with${Caret}N(1) }"))
  }

  /**
   * Should be the parameter. Go to Declaration and the reference search follow `sourceElement`; the element that
   * the reference resolves to still names itself as where to navigate, and it is not in a file.
   */
  def testKnownLimitation_navigationElementOfASetterIsTheInjectedMethod(): Unit = {
    val target = referenceAtCaret(Header + s"object Use { val foo: Foo = ???; foo.with${Caret}N(1) }").resolve()
    assertEquals("injected ScFunctionDefinition withN", describe(target.getNavigationElement))
  }

  def testApplyLeadsToTheConstructor(): Unit =
    assertEquals(Seq("ScPrimaryConstructor Foo"), declarationsAtCaret(Header + s"object Use { val foo = Foo.app${Caret}ly(1, \"\") }"))

  def testApplyWithoutItsNameLeadsToTheConstructor(): Unit =
    assertEquals(Seq("ScPrimaryConstructor Foo"), declarationsAtCaret(Header + s"object Use { val foo = ${Caret}Foo(1, \"\") }"))

  // -- rename ------------------------------------------------------------------------------------

  private val BeforeRename =
    s"""import dataclass.data
       |@data class Foo(${Caret}n: Int, s: String) {
       |  def bare = n
       |  def viaThis = this.n
       |}
       |object Use {
       |  val foo: Foo = ???
       |  val field = foo.n
       |  val made = Foo(n = 1, s = "")
       |  val madeNew = new Foo(n = 1, s = "")
       |  val set = foo.withN(2)
       |  val setNamed = foo.withN(n = 2)
       |}
       |"""

  /**
   * Renamed as they should be: the parameter, its uses as a field inside and outside the class, the named
   * argument of the injected `apply` and the named argument of the setter.
   *
   * Two lines are wrong afterwards:
   *  - `foo.withN(2)` becomes `foo.count(2)`, and the same for the named form. A use of a member linked with
   *    `sourceElement` is rewritten to the new name of the source element. Right would be `withCount`; leaving
   *    `withN` alone would at least keep the call a call of a setter.
   *  - `new Foo(n = 1, ...)` keeps `n`. The named argument refers to a parameter of the rewritten constructor
   *    (`rewriteConstructorParameters`), which is not linked to the written parameter.
   */
  def testKnownLimitation_renameOfAParameter(): Unit = {
    configure(BeforeRename)
    myFixture.renameElementAtCaret("count")
    assertEquals(
      """import dataclass.data
        |@data class Foo(count: Int, s: String) {
        |  def bare = count
        |  def viaThis = this.count
        |}
        |object Use {
        |  val foo: Foo = ???
        |  val field = foo.count
        |  val made = Foo(count = 1, s = "")
        |  val madeNew = new Foo(n = 1, s = "")
        |  val set = foo.count(2)
        |  val setNamed = foo.count(count = 2)
        |}
        |""".stripMargin,
      myFixture.getFile.getText)
  }

  /** The same gap seen by a reference search: the named argument of `new Foo(n = ...)` is not a use of `n`. */
  def testKnownLimitation_namedArgumentOfTheRewrittenConstructorIsNotAUsage(): Unit = {
    configure(BeforeRename)
    val parameter = PsiTreeUtil.getParentOfType(
      myFixture.getFile.findElementAt(myFixture.getCaretOffset), classOf[ScClassParameter], false)
    val usages = ReferencesSearch.search(parameter).findAll().asScala.toSeq
      .sortBy(_.getElement.getTextOffset).map(_.getElement.getParent.getText)
    assertEquals(
      Seq("def bare = n", "def viaThis = this.n", "val field = foo.n", "n = 1", "foo.withN(2)", "foo.withN(n = 2)", "n = 2"),
      usages)
  }

  def testClassIsFinal(): Unit = {
    configure(Header)
    val foo = PsiTreeUtil.findChildOfType(myFixture.getFile, classOf[ScClass])
    assertTrue(foo.hasModifierPropertyScala("final"))
    assertEquals(
      Seq("_root_.scala.Product", "scala.Serializable", "_root_.java.lang.Object"),
      foo.extendsBlock.superTypes.map(_.canonicalText))
  }
}
