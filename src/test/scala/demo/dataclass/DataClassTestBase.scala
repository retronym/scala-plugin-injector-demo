package demo.dataclass

import com.intellij.lang.annotation.HighlightSeverity
import com.intellij.openapi.application.WriteAction
import com.intellij.openapi.module.{Module, ModuleManager}
import com.intellij.openapi.project.Project
import com.intellij.openapi.projectRoots.{JavaSdk, Sdk}
import com.intellij.openapi.roots.ModuleRootModificationUtil
import com.intellij.openapi.roots.ui.configuration.libraryEditor.ExistingLibraryEditor
import com.intellij.openapi.util.TextRange
import com.intellij.openapi.vfs.{JarFileSystem, VirtualFile}
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.testFramework.fixtures.{DefaultLightProjectDescriptor, LightJavaCodeInsightFixtureTestCase}
import com.intellij.testFramework.{LightProjectDescriptor, PsiTestUtil}
import org.jetbrains.plugins.scala.lang.psi.api.expr.ScExpression
import org.jetbrains.plugins.scala.lang.psi.types.{Context, TypePresentationContext}
import org.jetbrains.plugins.scala.project.{ScalaLibraryProperties, ScalaLibraryType}

import java.io.File
import java.nio.file.Path
import scala.jdk.CollectionConverters._

/**
 * A light IDE fixture with a Scala 2.13 SDK and data-class on the module classpath.
 *
 * The Scala plugin's own base class for this, `ScalaLightCodeInsightFixtureTestCase`, lives in its test
 * sources and is not part of the released plugin, so this rebuilds the part of it that matters: a library
 * of kind "Scala SDK" attached to the light project's module.
 */
abstract class DataClassTestBase extends LightJavaCodeInsightFixtureTestCase {

  override protected def getProjectDescriptor: LightProjectDescriptor = DataClassTestBase.Descriptor

  protected val Caret = "<caret>"

  protected def configure(sample: Sample): Unit = configure(sample.source)

  protected def configure(text: String): Unit =
    myFixture.configureByText("Sample.scala", text.stripMargin)

  /** Errors of the configured file, each as `source line | message`. */
  protected def errors(): Seq[String] = {
    val document = myFixture.getEditor.getDocument
    def lineAt(offset: Int): String = {
      val line = document.getLineNumber(offset)
      document.getText(new TextRange(document.getLineStartOffset(line), document.getLineEndOffset(line))).trim
    }
    myFixture.doHighlighting(HighlightSeverity.ERROR).asScala.toSeq
      .sortBy(_.getStartOffset)
      .map(info => s"${lineAt(info.getStartOffset)} | ${info.getDescription}")
  }

  protected def errorsIn(text: String): Seq[String] = {
    configure(text)
    errors()
  }

  /** Type of the expression between `<selection>` and `</selection>`. */
  protected def typeOfSelection(text: String): String = {
    configure(text)
    val selection = myFixture.getEditor.getSelectionModel
    val expression = PsiTreeUtil.findElementOfClassAtRange(
      myFixture.getFile, selection.getSelectionStart, selection.getSelectionEnd, classOf[ScExpression])
    assert(expression != null, "no expression at the selection")
    expression.`type`() match {
      case Right(tpe)    => tpe.presentableText(TypePresentationContext(expression), Context(expression))
      case Left(failure) => s"<no type: $failure>"
    }
  }

  /** Names offered by basic completion at `<caret>`. */
  protected def completionsAt(text: String): Seq[String] = {
    configure(text)
    myFixture.completeBasic()
    Option(myFixture.getLookupElementStrings).fold(Seq.empty[String])(_.asScala.toSeq)
  }
}

object DataClassTestBase {

  private def classpath(property: String): Seq[Path] =
    sys.props(property).split(File.pathSeparator).toSeq.map(Path.of(_))

  private def jarRoot(jar: Path): VirtualFile = {
    val root = JarFileSystem.getInstance().refreshAndFindFileByPath(s"$jar!/")
    assert(root != null, s"not found: $jar")
    root
  }

  /** One descriptor instance, so the light project is set up once and shared by all tests. */
  object Descriptor extends DefaultLightProjectDescriptor {

    // The platform's mock JDK is part of the IntelliJ sources, not of the distribution; the JDK that runs the tests will do.
    override def getSdk: Sdk = JavaSdk.getInstance().createJdk("test-jdk", sys.props("java.home"), false)

    override def setUpProject(project: Project, handler: LightProjectDescriptor.SetupHandler): Unit = {
      super.setUpProject(project, handler)
      addScalaSdkAndLibraries(ModuleManager.getInstance(project).getModules.head)
    }

    private def addScalaSdkAndLibraries(module: Module): Unit = {
      val libraryJars = classpath("demo.library.classpath")
      val compilerJars = classpath("demo.scalac.classpath").filter(_.getFileName.toString.startsWith("scala-"))
      val scalaVersion = libraryJars.map(_.getFileName.toString).collectFirst {
        case s"scala-library-$version.jar" => version
      }

      val (sdkJars, otherJars) = libraryJars.partition(_.getFileName.toString.startsWith("scala-library"))
      val sdk = PsiTestUtil.addProjectLibrary(module, "scala-sdk", sdkJars.map(jarRoot).asJava, java.util.List.of[VirtualFile]())
      WriteAction.runAndWait { () =>
        val editor = new ExistingLibraryEditor(sdk, null)
        editor.setType(ScalaLibraryType())
        editor.setProperties(ScalaLibraryProperties(scalaVersion, compilerJars, Seq.empty))
        editor.commit()
      }
      ModuleRootModificationUtil.addModuleLibrary(
        module, "data-class", otherJars.map(jar => jarRoot(jar).getUrl).asJava, java.util.List.of[String]())
    }
  }
}
