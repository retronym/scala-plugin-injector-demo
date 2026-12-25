package demo.dataclass

import junit.framework.Test
import testkit.{CaseTest, KitConfig}

import java.nio.file.Path

/** One test per file in `src/test/cases/dataclass`. To add a test, add a file. */
class DataClassCases(file: Path) extends CaseTest(file, DataClassCases.Config)

object DataClassCases {

  val Config: KitConfig = KitConfig(
    libraryJars   = KitConfig.classpathProperty("demo.library.classpath"),
    scalacJars    = KitConfig.classpathProperty("demo.scalac.classpath"),
    scalacOptions = Seq("-Ymacro-annotations"),
  )

  def suite(): Test = CaseTest.suite("data-class", Path.of(sys.props("demo.cases"), "dataclass"))(new DataClassCases(_))
}
