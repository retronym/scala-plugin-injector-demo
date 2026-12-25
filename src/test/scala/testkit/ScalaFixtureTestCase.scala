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
import org.jetbrains.plugins.scala.lang.psi.api.base.ScReference
import org.jetbrains.plugins.scala.lang.psi.api.expr.ScExpression
import org.jetbrains.plugins.scala.lang.psi.api.statements.{ScFunction, ScValueOrVariable}
import org.jetbrains.plugins.scala.lang.psi.api.toplevel.typedef.{ScMember, ScTypeDefinition}
import org.jetbrains.plugins.scala.lang.psi.types.result.TypeResult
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

  /**
   * What an injector did that it must not: asked for a type while the Scala plugin was collecting members from
   * it, or answered a question in a way that led to the same question again.
   */
  private val violations = scala.collection.mutable.LinkedHashSet.empty[String]

  /** For a test that provokes one on purpose. */
  protected def takeInjectorViolations(): Seq[String] = violations.synchronized { val taken = violations.toSeq; violations.clear(); taken }

  private def firstLine(element: com.intellij.psi.PsiElement): String = element.getText.linesIterator.nextOption().getOrElse("")

  override protected def setUp(): Unit = {
    super.setUp()
    SyntheticMembersInjector.onTypeRequestedWhileCollecting = (injector, element) => violations.synchronized {
      violations += s"${injector.getClass.getSimpleName} asked for the type of `${firstLine(element)}` while members were collected"
    }
    SyntheticMembersInjector.onReentered = (injector, question, element) => violations.synchronized {
      violations += s"${injector.getClass.getSimpleName}.$question for `${firstLine(element)}` led to the same question again"
    }
    config.supportSources.foreach { source =>
      myFixture.addFileToProject(s"support/${source.getFileName}", new String(Files.readAllBytes(source), UTF_8))
    }
  }

  /**
   * An injector that asks for a type while members are being collected can get an answer that depends on the
   * members still missing. One whose answer leads to the same question gets the answer of an injector that does
   * nothing for the inner question, and what was computed from that may be cached. Every test of the kit fails
   * on either.
   */
  override protected def tearDown(): Unit = {
    SyntheticMembersInjector.onTypeRequestedWhileCollecting = null
    SyntheticMembersInjector.onReentered = null
    val found = takeInjectorViolations()
    super.tearDown()
    if (found.nonEmpty) org.junit.Assert.fail(found.mkString("\n", "\n", "\n"))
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

  /**
   * What is wrong inside the text that injectors produced for the type definitions of the configured file and
   * their companions. The IDE shows errors of physical files only, so a mistake in injected text is otherwise
   * seen at best as a wrong type somewhere else.
   *
   * Reported: a reference in injected text that does not resolve, a member whose type cannot be computed, and a
   * member without a written type whose type is `Nothing`, which is what a body with an error is given.
   * Not reported, because only the annotator of the Scala plugin knows them and it runs on files: type
   * mismatches, wrong arguments, missing implicits.
   */
  protected def injectedTextProblems(): Seq[String] = {
    val written    = PsiTreeUtil.findChildrenOfType(myFixture.getFile, classOf[ScTypeDefinition]).asScala.toSeq
    val companions = written.flatMap(_.fakeCompanionModule)
    for {
      owner   <- written ++ companions
      member  <- (owner.syntheticMethods ++ owner.syntheticMembers ++ owner.syntheticTypeDefinitions).distinct
      problem <- problemsOf(member)
    } yield s"injected into ${owner.getClass.getSimpleName.stripSuffix("Impl").stripPrefix("Sc").toLowerCase} ${owner.name}: `${firstLine(member)}`: $problem"
  }

  private def problemsOf(member: ScMember): Seq[String] = {
    val all = PsiTreeUtil.findChildrenOfType(member, classOf[ScReference]).asScala.toSeq
      .filter(_.multiResolveScala(false).isEmpty)
    // A reference whose qualifier does not resolve does not resolve either, and what follows the first failure
    // is usually a consequence of it: report the innermost, first one.
    val unresolved = all.filterNot(outer => all.exists(inner => (inner ne outer) && PsiTreeUtil.isAncestor(outer, inner, true)))
      .sortBy(_.getTextRange.getStartOffset).headOption.toSeq
      .map(r => s"`${r.getText}` does not resolve")
    def typed(result: TypeResult, written: Boolean): Option[String] = result match {
      case Left(_)                             => Some("has no type")
      case Right(tpe) if !written && tpe.isNothing => Some("its type is Nothing and none is written, so its body probably has an error")
      case _                                   => None
    }
    val tpe = member match {
      case f: ScFunction if !f.isConstructor => typed(f.returnType, f.returnTypeElement.isDefined)
      case v: ScValueOrVariable              => typed(v.`type`(), v.typeElement.isDefined)
      case _                                 => None
    }
    (unresolved ++ tpe).distinct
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
