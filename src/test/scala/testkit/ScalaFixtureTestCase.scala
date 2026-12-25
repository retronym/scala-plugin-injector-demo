package testkit

import com.intellij.lang.annotation.HighlightSeverity
import com.intellij.openapi.application.WriteAction
import com.intellij.openapi.module.{Module, ModuleManager}
import com.intellij.openapi.project.Project
import com.intellij.openapi.projectRoots.{JavaSdk, Sdk}
import com.intellij.openapi.roots.ModuleRootModificationUtil
import com.intellij.openapi.roots.ui.configuration.libraryEditor.ExistingLibraryEditor
import com.intellij.openapi.vfs.{JarFileSystem, VirtualFile}
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.testFramework.fixtures.{DefaultLightProjectDescriptor, LightJavaCodeInsightFixtureTestCase}
import com.intellij.testFramework.{LightProjectDescriptor, PsiTestUtil}
import org.jetbrains.plugins.scala.lang.psi.api.expr.ScExpression
import org.jetbrains.plugins.scala.lang.psi.impl.toplevel.typedef.SyntheticMembersInjector
import org.jetbrains.plugins.scala.lang.psi.types.{Context, TypePresentationContext}
import org.jetbrains.plugins.scala.project.{ScalaLibraryProperties, ScalaLibraryType}

import java.io.File
import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.{Files, Path}
import scala.jdk.CollectionConverters._

/**
 * What a suite of injector tests runs against.
 *
 * @param libraryJars    the module classpath in the IDE and the classpath for scalac; must contain scala-library
 * @param scalacJars     scala-compiler and what it needs, plus `testkit.ScalacDriver`; empty to skip scalac
 * @param scalacOptions  for example `-Ymacro-annotations` or `-Xplugin:...`
 * @param scalacOnlyJars more classpath for scalac alone, for example what a compiler plugin looks up by name
 * @param supportSources Scala sources added to the IDE project next to each case, for example stubs of a
 *                       library that is not available as a jar
 */
final case class KitConfig(
  libraryJars: Seq[Path],
  scalacJars: Seq[Path] = Nil,
  scalacOptions: Seq[String] = Nil,
  scalacOnlyJars: Seq[Path] = Nil,
  supportSources: Seq[Path] = Nil,
) {
  lazy val scalac: Option[Scalac] =
    if (scalacJars.isEmpty) None else Some(new Scalac(scalacJars, libraryJars ++ scalacOnlyJars, scalacOptions))

  private[testkit] lazy val descriptor: LightProjectDescriptor = new ScalaFixtureTestCase.Descriptor(this)
}

object KitConfig {
  def classpathProperty(name: String): Seq[Path] =
    sys.props(name).split(File.pathSeparator).toSeq.filter(_.nonEmpty).map(Path.of(_))
}

/**
 * A light IDE fixture whose module has a Scala 2.13 SDK and the libraries of `config`.
 *
 * The Scala plugin's own base class for this, `ScalaLightCodeInsightFixtureTestCase`, is in its test sources
 * and not in the released plugin. This rebuilds the part that matters: a library of kind "Scala SDK"
 * attached to the light project's module.
 */
abstract class ScalaFixtureTestCase(protected val config: KitConfig) extends LightJavaCodeInsightFixtureTestCase {

  override protected def getProjectDescriptor: LightProjectDescriptor = config.descriptor

  protected val Caret = "<caret>"

  /** Each time an injector asked for a type while the Scala plugin was collecting members from it. */
  private val typeRequests = scala.collection.mutable.LinkedHashSet.empty[String]

  /** For a test that provokes such a request on purpose. */
  protected def takeTypeRequests(): Seq[String] = { val taken = typeRequests.toSeq; typeRequests.clear(); taken }

  override protected def setUp(): Unit = {
    super.setUp()
    SyntheticMembersInjector.onTypeRequestedWhileCollecting = (injector, element) => typeRequests.synchronized {
      typeRequests += s"${injector.getClass.getSimpleName} asked for the type of `${element.getText.linesIterator.nextOption().getOrElse("")}`"
    }
    config.supportSources.foreach { source =>
      myFixture.addFileToProject(s"support/${source.getFileName}", new String(Files.readAllBytes(source), UTF_8))
    }
  }

  /**
   * An injector that asks for a type while members are being collected can get an answer that depends on the
   * members still missing, so every test of the kit fails if one does.
   */
  override protected def tearDown(): Unit = {
    SyntheticMembersInjector.onTypeRequestedWhileCollecting = null
    val requests = takeTypeRequests()
    super.tearDown()
    if (requests.nonEmpty)
      org.junit.Assert.fail(requests.mkString("an injector asked for a type while collecting members:\n", "\n", ""))
  }

  protected def configure(text: String): Unit =
    myFixture.configureByText("Case.scala", text.stripMargin)

  /** Errors of the configured file as (line from 1, message). */
  protected def errorsByLine(): Seq[(Int, String)] = {
    val document = myFixture.getEditor.getDocument
    myFixture.doHighlighting(HighlightSeverity.ERROR).asScala.toSeq
      .sortBy(_.getStartOffset)
      .map(info => (document.getLineNumber(info.getStartOffset) + 1, info.getDescription))
  }

  /** Errors of the configured file, each as `source line | message`. */
  protected def errors(): Seq[String] = {
    val lines = myFixture.getEditor.getDocument.getText.linesIterator.toIndexedSeq
    errorsByLine().map { case (line, message) => s"${lines(line - 1).trim} | $message" }
  }

  protected def errorsIn(text: String): Seq[String] = {
    configure(text)
    errors()
  }

  /** Type of the expression covering the given range of the configured file. */
  protected def typeOfRange(start: Int, end: Int): String = {
    val expression = PsiTreeUtil.findElementOfClassAtRange(myFixture.getFile, start, end, classOf[ScExpression])
    if (expression == null) "<no expression>"
    else expression.`type`() match {
      case Right(tpe) => tpe.presentableText(TypePresentationContext(expression), Context(expression))
      case Left(_)    => "<no type>"
    }
  }

  /** Type of the expression between `<selection>` and `</selection>`. */
  protected def typeOfSelection(text: String): String = {
    configure(text)
    val selection = myFixture.getEditor.getSelectionModel
    typeOfRange(selection.getSelectionStart, selection.getSelectionEnd)
  }

  /** Names offered by basic completion at `<caret>`. */
  protected def completionsAt(text: String): Seq[String] = {
    configure(text)
    myFixture.completeBasic()
    Option(myFixture.getLookupElementStrings).fold(Seq.empty[String])(_.asScala.toSeq)
  }
}

object ScalaFixtureTestCase {

  private def root(path: Path): VirtualFile = {
    val file =
      if (Files.isDirectory(path)) com.intellij.openapi.vfs.LocalFileSystem.getInstance().refreshAndFindFileByNioFile(path)
      else JarFileSystem.getInstance().refreshAndFindFileByPath(s"$path!/")
    assert(file != null, s"not found: $path")
    file
  }

  /** One instance per `KitConfig`, so the light project is set up once and shared by the tests of a suite. */
  private[testkit] final class Descriptor(config: KitConfig) extends DefaultLightProjectDescriptor {

    // The platform's mock JDK is part of the IntelliJ sources, not of the distribution; the JDK running the tests will do.
    override def getSdk: Sdk = JavaSdk.getInstance().createJdk("test-jdk", sys.props("java.home"), false)

    override def setUpProject(project: Project, handler: LightProjectDescriptor.SetupHandler): Unit = {
      super.setUpProject(project, handler)
      addScalaSdkAndLibraries(ModuleManager.getInstance(project).getModules.head)
    }

    private def addScalaSdkAndLibraries(module: Module): Unit = {
      def name(path: Path) = path.getFileName.toString
      val scalaVersion = config.libraryJars.map(name).collectFirst { case s"scala-library-$version.jar" => version }
      assert(scalaVersion.isDefined, s"no scala-library in ${config.libraryJars}")
      val compilerJars = config.scalacJars.filter(name(_).startsWith("scala-"))

      val (sdkJars, otherJars) = config.libraryJars.partition(name(_).startsWith("scala-library"))
      val sdk = PsiTestUtil.addProjectLibrary(module, "scala-sdk", sdkJars.map(root).asJava, java.util.List.of[VirtualFile]())
      WriteAction.runAndWait { () =>
        val editor = new ExistingLibraryEditor(sdk, null)
        editor.setType(ScalaLibraryType())
        editor.setProperties(ScalaLibraryProperties(scalaVersion, compilerJars, Seq.empty))
        editor.commit()
      }
      if (otherJars.nonEmpty)
        ModuleRootModificationUtil.addModuleLibrary(
          module, "libraries", otherJars.map(root(_).getUrl).asJava, java.util.List.of[String]())
    }
  }
}
