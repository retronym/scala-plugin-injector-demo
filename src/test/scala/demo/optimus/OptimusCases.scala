package demo.optimus

import junit.framework.Test
import testkit.{CaseTest, KitConfig}

import java.io.File
import java.nio.file.Path

/**
 * One test per file in `src/test/cases/optimus`.
 *
 * The scalac side is the real entity plugin, built from a checkout of optimus-cirrus, compiling against the
 * stubs in `optimus/stubs` and stopping after typer. Without a checkout only the IDE side runs.
 */
class OptimusCases(file: Path) extends CaseTest(file, OptimusCases.Config)

object OptimusCases {

  private val plugin = KitConfig.classpathProperty("demo.optimus.plugin.classpath")

  val Config: KitConfig = KitConfig(
    libraryJars    = KitConfig.classpathProperty("demo.optimus.library.classpath"),
    scalacJars     = if (plugin.isEmpty) Nil else KitConfig.classpathProperty("demo.scalac.classpath"),
    scalacOptions  = Seq(s"-Xplugin:${plugin.mkString(File.pathSeparator)}", "-Ystop-after:typer"),
    // The plugin looks up classes of its own staging half on the compilation classpath.
    scalacOnlyJars = KitConfig.classpathProperty("demo.optimus.staging.classpath").take(1),
  )

  def suite(): Test = CaseTest.suite("optimus", Path.of(sys.props("demo.cases"), "optimus"))(new OptimusCases(_))
}
