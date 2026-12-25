package testkit

import com.intellij.util.ThrowableRunnable
import junit.framework.{Test, TestSuite}
import org.junit.Assert

import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.{Files, Path}
import scala.jdk.CollectionConverters._

import CaseFile._

/**
 * Runs one case file through the IDE and through scalac and checks both against the markers in the file.
 *
 * Because both sides are held to the same markers, a file without one-sided markers passes only when the IDE
 * and scalac agree, and nobody writes down what the IDE is expected to print.
 */
abstract class CaseTest(file: Path, config: KitConfig) extends ScalaFixtureTestCase(config) {

  setName(file.getFileName.toString.stripSuffix(".scala"))

  private val caseFile = CaseFile(file.getFileName.toString, new String(Files.readAllBytes(file), UTF_8))

  // `runTest` looks up a method called `getName`; a case has none, so run the check in its place.
  override protected def runTestRunnable(testRunnable: ThrowableRunnable[Throwable]): Unit = {
    val problems = config.scalac.toSeq.flatMap(checkScalac) ++ checkIde()
    if (problems.nonEmpty)
      Assert.fail(problems.map(p => s"${caseFile.name}:$p").mkString(s"\n", "\n", "\n"))
  }

  // -- scalac -------------------------------------------------------------------------------------

  private def scalacSource(absent: Option[(RangeMarker, String)]): String = caseFile.rewritten { marker =>
    marker.expectation match {
      case TypeIs(tpe, _) => s"_root_.testkit.Expect.tpe[$tpe](${marker.expression})"
      case Members(present, _) =>
        val names = present ++ absent.collect { case (`marker`, name) => name }
        if (names.isEmpty) marker.expression
        else s"{ val q$$ = (${marker.expression}); import q$$.{${names.mkString(", ")}}; q$$ }"
    }
  }

  private def checkScalac(scalac: Scalac): Seq[String] = {
    val errors = scalac.errors(caseFile.name, scalacSource(None))
    val byLine = errors.groupMap(_._1)(_._2)

    val unexpected = errors.collect {
      case (line, message) if !caseFile.errorMarkers.get(line).exists(_.scalacReports) =>
        s"$line: scalac reports an error on a line that is not marked: ${message.linesIterator.next()}"
    }
    val missing = caseFile.errorMarkers.toSeq.sortBy(_._1).flatMap {
      case (line, marker) if marker.scalacReports =>
        byLine.get(line) match {
          case None => Some(s"$line: marked `${marker.side}`, but scalac reports no error on this line")
          case Some(messages) =>
            marker.detail.filter(_ => marker.side == Side.Both).filterNot(d => messages.exists(_.contains(d))).map { d =>
              s"$line: scalac's error does not mention '$d': ${messages.mkString("; ")}"
            }
        }
      case _ => None
    }
    // A member that should be absent is checked by importing it and expecting that to fail.
    val absent = for {
      marker <- caseFile.rangeMarkers
      name   <- marker.expectation match { case Members(_, absent) => absent; case _ => Nil }
      if !scalac.errors(caseFile.name, scalacSource(Some(marker -> name))).exists(e => e._1 == marker.line && e._2.contains(name))
    } yield s"${marker.line}: scalac accepts `${marker.expression}.$name`, which is marked as absent"

    unexpected ++ missing ++ absent
  }

  // -- IDE ----------------------------------------------------------------------------------------

  private def checkIde(): Seq[String] = {
    configure(caseFile.text)
    val errors = errorsByLine()
    val byLine = errors.groupMap(_._1)(_._2)

    val unexpected = errors.collect {
      case (line, message) if !caseFile.errorMarkers.get(line).exists(_.ideReports) =>
        s"$line: the IDE reports an error on a line that is not marked: $message"
    }
    val missing = caseFile.errorMarkers.toSeq.sortBy(_._1).collect {
      case (line, marker) if marker.ideReports && !byLine.contains(line) =>
        if (marker.side == Side.IdeOnly) s"$line: marked `${marker.side}`, but the IDE no longer reports an error here; remove the marker"
        else s"$line: marked `${marker.side}`, but the IDE reports no error on this line"
    }
    val types = caseFile.rangeMarkers.flatMap { marker =>
      marker.expectation match {
        case TypeIs(tpe, ideSays) =>
          val actual   = typeOfRange(marker.expressionStart, marker.expressionEnd)
          val expected = ideSays.getOrElse(tpe)
          def normal(s: String) = s.replaceAll("\\s+", "")
          if (normal(actual) == normal(expected)) None
          else if (ideSays.isDefined && normal(actual) == normal(tpe))
            Some(s"${marker.line}: the IDE now gives `${marker.expression}` the type $tpe; remove `ide: ${ideSays.get}`")
          else Some(s"${marker.line}: the IDE gives `${marker.expression}` the type $actual, expected $expected")
        case _ => None
      }
    }
    val members = caseFile.rangeMarkers.flatMap { marker =>
      marker.expectation match {
        case Members(present, absent) =>
          // Completion needs the caret after a dot, which is not valid Scala, so it runs on a copy of the file.
          val offered = completionsAt(
            caseFile.text.substring(0, marker.start) + marker.expression + "." + Caret + caseFile.text.substring(marker.end)).toSet
          present.filterNot(offered).map(n => s"${marker.line}: completion after `${marker.expression}.` does not offer $n") ++
            absent.filter(offered).map(n => s"${marker.line}: completion after `${marker.expression}.` offers $n, which is marked as absent")
        case _ => Nil
      }
    }
    // Last, so that the file is the case again and not the copy made for completion.
    configure(caseFile.text)
    unexpected ++ missing ++ types ++ members ++ injectedTextProblems().map("injected text: " + _)
  }
}

object CaseTest {

  /** A JUnit suite with one test per `.scala` file in `directory`. */
  def suite(name: String, directory: Path)(test: Path => CaseTest): Test = {
    val suite = new TestSuite(name)
    val files = Files.list(directory).iterator().asScala.filter(_.toString.endsWith(".scala")).toSeq.sortBy(_.toString)
    files.foreach(file => suite.addTest(test(file)))
    suite
  }
}
