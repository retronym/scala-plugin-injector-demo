package demo.dataclass

import org.junit.Assert._
import org.junit.Test

import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.{Files, Path}
import scala.jdk.CollectionConverters._
import scala.sys.process._

/**
 * Runs scalac 2.13 with `-Ymacro-annotations` and data-class over the samples, so that "scalac accepts this"
 * and "scalac rejects this" in [[Samples]] are observed rather than assumed.
 */
class ScalacAgreementTest {

  private val scalacClasspath = sys.props("demo.scalac.classpath")

  private def scalac(samples: Seq[Sample]): (Int, String) = {
    val dir = Files.createTempDirectory("scalac-agreement")
    try {
      val sources = samples.map { s =>
        Files.write(dir.resolve(s"${s.name}.scala"), s.source.getBytes(UTF_8)).toString
      }
      val out = Files.createDirectory(dir.resolve("out"))
      val java = Path.of(sys.props("java.home"), "bin", "java").toString
      val command = Seq(java, "-cp", scalacClasspath, "scala.tools.nsc.Main",
        "-Ymacro-annotations", "-usejavacp", "-d", out.toString) ++ sources
      val output = new StringBuilder
      val exit = command.!(ProcessLogger(line => output.append(line).append('\n')))
      (exit, output.toString)
    } finally {
      Files.walk(dir).iterator().asScala.toSeq.reverse.foreach(Files.delete)
    }
  }

  @Test def acceptedSamplesCompile(): Unit = {
    val (exit, output) = scalac(Samples.all.filter(_.scalacAccepts))
    assertEquals(output, 0, exit)
  }

  @Test def rejectedSamplesFailWithTheExpectedError(): Unit =
    Samples.all.filterNot(_.scalacAccepts).foreach { sample =>
      val (exit, output) = scalac(Seq(sample))
      assertNotEquals(s"scalac accepted ${sample.name}", 0, exit)
      assertTrue(s"${sample.name}: expected '${sample.scalac.get}' in\n$output", output.contains(sample.scalac.get))
    }

  @Test def onlyLimitationsDisagreeWithScalac(): Unit =
    Samples.all.foreach { sample =>
      assertEquals(
        s"${sample.name}: a sample is a known limitation exactly when the IDE and scalac disagree",
        sample.scalacAccepts != sample.ideAccepts,
        sample.limitation.isDefined,
      )
    }
}
