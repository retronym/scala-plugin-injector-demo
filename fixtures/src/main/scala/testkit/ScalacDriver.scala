package testkit

import scala.reflect.internal.util.BatchSourceFile
import scala.tools.nsc.io.VirtualDirectory
import scala.tools.nsc.reporters.StoreReporter
import scala.tools.nsc.{Global, Settings}

/**
 * Type-checks one source with real scalac and returns its errors.
 *
 * The test JVM loads this class, with scala-compiler, in a class loader of its own, so the signature
 * uses only JDK types.
 */
object ScalacDriver {

  private val ExpectSource =
    """package testkit
      |object Expect {
      |  final class Tpe[T] { def apply[A](a: A)(implicit ev: A =:= T): A = a }
      |  def tpe[T]: Tpe[T] = new Tpe[T]
      |}
      |""".stripMargin

  /** @return one `line<TAB>message` per error; line 0 for errors without a position */
  def compile(fileName: String, source: String, options: Array[String], classpath: String): Array[String] = {
    val optionErrors = List.newBuilder[String]
    val settings = new Settings(message => optionErrors += s"0\t$message")
    settings.processArguments(options.toList, processAll = true)
    settings.usejavacp.value = false
    settings.classpath.value = classpath
    if (settings.stopAfter.value.isEmpty) settings.stopAfter.value = List("refchecks")
    settings.outputDirs.setSingleOutput(new VirtualDirectory("(memory)", None))

    val reporter = new StoreReporter(settings)
    val global = new Global(settings, reporter)
    new global.Run().compileSources(List(
      new BatchSourceFile(fileName, source),
      new BatchSourceFile("Expect.scala", ExpectSource),
    ))
    val errors = reporter.infos.toList.filter(_.severity == reporter.ERROR).map { info =>
      val line = if (info.pos.isDefined && info.pos.source.file.name == fileName) info.pos.line else 0
      s"$line\t${info.msg}"
    }
    (optionErrors.result() ++ errors).toArray
  }
}
