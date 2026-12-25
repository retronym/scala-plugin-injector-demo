package demo.optimus

import com.intellij.codeInsight.navigation.actions.GotoDeclarationAction
import com.intellij.psi.search.searches.ReferencesSearch
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.psi.{PsiElement, PsiNamedElement}
import org.jetbrains.plugins.scala.lang.psi.api.statements.params.ScClassParameter
import org.junit.Assert._

import scala.jdk.CollectionConverters._

/** Where Go to Declaration leads from an injected member, and what a reference search on a written member finds. */
class OptimusNavigationTest extends testkit.ScalaFixtureTestCase(OptimusCases.Config) {

  private val Entity =
    """import optimus.platform._
      |@stored @entity class Animal(@key val name: String, @indexed val city: String, val legs: Int) {
      |  @node def twice: Int = legs * 2
      |}
      |"""

  private def describe(element: PsiElement): String = element match {
    case named: PsiNamedElement => s"${named.getClass.getSimpleName.stripSuffix("Impl")} ${named.getName}"
    case other                  => other.getClass.getSimpleName.stripSuffix("Impl")
  }

  private def declarations(use: String): Seq[String] = {
    configure(Entity + s"object Use { $use }\n")
    GotoDeclarationAction.findAllTargetElements(getProject, myFixture.getEditor, myFixture.getCaretOffset)
      .toSeq.map(e => describe(e.getNavigationElement)).sorted
  }

  def testDescriptorOfAConstructorVal(): Unit =
    assertEquals(Seq("ScClassParameter name"), declarations(s"Animal.na${Caret}me"))

  def testDescriptorOfANode(): Unit =
    assertEquals(Seq("ScFunctionDefinition twice"), declarations(s"Animal.tw${Caret}ice"))

  def testKeyAccessor(): Unit =
    assertEquals(Seq("ScClassParameter name"), declarations(s"""Animal.ge${Caret}t("rex")"""))

  def testIndexDescriptor(): Unit =
    assertEquals(Seq("ScClassParameter city"), declarations(s"""Animal.ci${Caret}ty.find("x")"""))

  def testCreationMethod(): Unit =
    assertEquals(Seq("ScPrimaryConstructor Animal"), declarations(s"""Animal.uniq${Caret}ueInstance("rex", "x", 4)"""))

  def testUsagesOfAKeyIncludeItsDescriptorAndAccessors(): Unit = {
    configure(
      Entity.replace("@key val name", s"@key val ${Caret}name") +
        """object Use {
          |  val animal = Animal.get("rex")
          |  val maybe = Animal.getOption("rex")
          |  val info = Animal.name
          |  val value = animal.name
          |  val other = Animal.city
          |}
          |""".stripMargin)
    val parameter = PsiTreeUtil.getParentOfType(
      myFixture.getFile.findElementAt(myFixture.getCaretOffset), classOf[ScClassParameter], false)
    val usages = ReferencesSearch.search(parameter).findAll().asScala.toSeq
      .sortBy(_.getElement.getTextOffset).map(_.getElement.getText)
    assertEquals(Seq("Animal.get", "Animal.getOption", "Animal.name", "animal.name"), usages)
  }
}
