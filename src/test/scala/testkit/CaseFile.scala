package testkit

import scala.util.matching.Regex

/**
 * A Scala source with its expectations written as comments.
 *
 * {{{
 *   foo.copy()                          // error
 *   foo.copy()                          // error: copy is not a member
 *   this.n                              // ide-only-error: why the IDE is wrong
 *   class Sub extends Foo               // scalac-only-error: why the IDE misses it
 *   /*<*/foo.n/*>: Int*/                // the expression has this type
 *   /*<*/foo.n/*>: Int; ide: Any*/      // ... and the IDE is known to say something else
 *   /*<*/foo/*>. n, withN, !copy*/      // completion after `foo.` offers n and withN, and not copy
 * }}}
 *
 * A line without an error marker must be free of errors in both scalac and the IDE.
 */
final case class CaseFile(name: String, text: String) {

  import CaseFile._

  val lines: IndexedSeq[String] = text.linesIterator.toIndexedSeq

  /** Line number (from 1) to the expectation written on it. */
  val errorMarkers: Map[Int, ErrorMarker] = lines.zipWithIndex.flatMap { case (line, index) =>
    ErrorMarkerPattern.findFirstMatchIn(line).map { m =>
      val detail = Option(m.group(2)).map(_.trim).filter(_.nonEmpty)
      (index + 1) -> ErrorMarker(Side.withName(m.group(1)), detail)
    }
  }.toMap

  val rangeMarkers: Seq[RangeMarker] = RangeMarkerPattern.findAllMatchIn(text).toSeq.map { m =>
    val line       = text.substring(0, m.start).count(_ == '\n') + 1
    val expression = m.group(1)
    val body       = m.group(3).trim
    val expectation = m.group(2) match {
      case ":" =>
        body.split(";\\s*ide:", 2) match {
          case Array(tpe, ide) => TypeIs(tpe.trim, Some(ide.trim))
          case _               => TypeIs(body, None)
        }
      case "." =>
        val names = body.split(",").map(_.trim).filter(_.nonEmpty).toSeq
        Members(names.filterNot(_.startsWith("!")), names.filter(_.startsWith("!")).map(_.drop(1)))
    }
    RangeMarker(line, m.start, m.end, m.start(1), m.end(1), expression, expectation)
  }

  /** The source with every range marker replaced; the replacements never add or remove a line. */
  def rewritten(replacement: RangeMarker => String): String = {
    val result = new java.lang.StringBuilder
    var last = 0
    rangeMarkers.foreach { marker =>
      result.append(text, last, marker.start).append(replacement(marker))
      last = marker.end
    }
    result.append(text, last, text.length).toString
  }
}

object CaseFile {

  object Side extends Enumeration {
    val Both: Value       = Value("error")
    val IdeOnly: Value    = Value("ide-only-error")
    val ScalacOnly: Value = Value("scalac-only-error")
  }

  /** @param detail for `error`, a fragment of scalac's message; for the one-sided markers, the reason */
  final case class ErrorMarker(side: Side.Value, detail: Option[String]) {
    def scalacReports: Boolean = side != Side.IdeOnly
    def ideReports: Boolean    = side != Side.ScalacOnly
  }

  sealed trait Expectation
  final case class TypeIs(tpe: String, ideSays: Option[String])        extends Expectation
  final case class Members(present: Seq[String], absent: Seq[String]) extends Expectation

  final case class RangeMarker(
    line: Int,
    start: Int,
    end: Int,
    expressionStart: Int,
    expressionEnd: Int,
    expression: String,
    expectation: Expectation,
  )

  private val ErrorMarkerPattern: Regex = """//\s*(error|ide-only-error|scalac-only-error)(?::(.*))?$""".r
  private val RangeMarkerPattern: Regex = """/\*<\*/(.*?)/\*>([:.])(.*?)\*/""".r
}
