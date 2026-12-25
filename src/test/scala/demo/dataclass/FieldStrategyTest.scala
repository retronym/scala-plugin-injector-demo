package demo.dataclass

import org.junit.Assert._

/**
 * The three ways the hook offers to make a constructor parameter a member, and what each one costs.
 *
 * None of them gives a clean file both inside and outside the class, which is the central limitation
 * of the hook for annotations like `@data`.
 */
class FieldStrategyTest extends testkit.ScalaFixtureTestCase(DataClassCases.Config) {

  private val Outside =
    """import dataclass.data
      |@data class Foo(n: Int, s: String)
      |object Use {
      |  val foo: Foo = ???
      |  val n: Int = foo.n
      |}
      |"""

  private val Inside =
    """import dataclass.data
      |@data class Foo(n: Int, s: String) {
      |  def bare: Int = n
      |  def viaThis: Int = this.n
      |  def viaOther(other: Foo): Int = other.n
      |}
      |"""

  private def withStrategy(strategy: String)(body: => Unit): Unit = {
    val previous = Option(System.getProperty(DataClassInjector.FieldsAsProperty))
    System.setProperty(DataClassInjector.FieldsAsProperty, strategy)
    try body
    finally previous.fold(System.clearProperty(DataClassInjector.FieldsAsProperty))(System.setProperty(DataClassInjector.FieldsAsProperty, _))
  }

  private val BrokenInside = Seq(
    "def viaThis: Int = this.n | Cannot resolve symbol n",
    "def viaOther(other: Foo): Int = other.n | Cannot resolve symbol n",
  )

  private def check(strategy: String, outside: Seq[String], inside: Seq[String]): Unit = withStrategy(strategy) {
    assertEquals("outside", outside.mkString("\n"), errorsIn(Outside).mkString("\n"))
    assertEquals("inside", inside.mkString("\n"), errorsIn(Inside).mkString("\n"))
  }

  /** `injectMembers("val n: Int = ???")`: right from outside, qualified references from the body are broken. */
  def testInjectedVal(): Unit = check("val", outside = Nil, inside = BrokenInside)

  /** `injectFunctions("def n: Int = ???")`: the same. */
  def testInjectedDef(): Unit = check("def", outside = Nil, inside = BrokenInside)

  /** Nothing injected for the fields: the body is fine and the field does not exist for anyone else. */
  def testNothingInjected(): Unit = check("none", outside = Seq("val n: Int = foo.n | Cannot resolve symbol n"), inside = Nil)
}
