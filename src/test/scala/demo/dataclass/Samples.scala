package demo.dataclass

/**
 * A Scala source using `@data`, with what scalac says about it and what the IDE says about it.
 *
 * `ScalacAgreementTest` compiles every sample with scalac and checks `scalac`.
 * `DataClassHighlightingTest` highlights every sample in the IDE and checks `ide`.
 *
 * @param scalac     `None` if scalac compiles the sample, otherwise a fragment of its error message
 * @param ide        the errors the IDE reports, as `highlighted text: message`; empty if the file is clean
 * @param limitation set, with an explanation, when the IDE and scalac disagree
 */
final case class Sample(
  name: String,
  code: String,
  scalac: Option[String] = None,
  ide: Seq[String] = Nil,
  limitation: Option[String] = None,
) {
  def source: String = s"package sample_$name\n\n${code.stripMargin.trim}\n"

  def scalacAccepts: Boolean = scalac.isEmpty
  def ideAccepts: Boolean    = ide.isEmpty
}

object Limitations {
  val ParameterAndMember: String =
    "A constructor parameter stays visible in the class body next to the member injected for it, so a reference " +
      "from the body to the field has two targets and is reported as unresolved."
  val NoModifiers: String =
    "The hook can add members and parents but cannot change the modifiers of the class, so the IDE does not know it is final."
  val MatchedByName: String =
    "The injector recognises the annotation by its simple name, as the bundled injectors do, so any annotation " +
      "called `data` is taken for `dataclass.data`."
}

object Samples {

  // ---------------------------------------------------------------------------------------------
  // scalac accepts
  // ---------------------------------------------------------------------------------------------

  val outside: Sample = Sample("outside",
    """import dataclass.data
      |
      |@data class Foo(n: Int, s: String)
      |
      |object Use {
      |  val foo = Foo(1, "")
      |  val viaNew = new Foo(1, "")
      |  val named = Foo(n = 1, s = "")
      |  val n: Int = foo.n
      |  val s: String = foo.s
      |  val updated: Foo = foo.withN(2).withS("a")
      |  val product: Product = foo
      |  val serializable: java.io.Serializable = foo
      |  val arity: Int = foo.productArity
      |  val element: Any = foo.productElement(0)
      |  val same: Boolean = foo == updated
      |  def byType(x: Any): Int = x match { case f: Foo => f.n; case _ => 0 }
      |}
      |""")

  val insideBody: Sample = Sample("insideBody",
    """import dataclass.data
      |
      |@data class Foo(n: Int, s: String) {
      |  def bare: Int = n
      |  def viaThis: Int = this.n
      |  def viaOther(other: Foo): Int = other.n
      |  def sum(other: Foo): Int = n + other.n
      |  def bump: Foo = withN(n + 1)
      |  val twice: Int = n * 2
      |  def shadowedByParam(n: String): String = n
      |  def shadowedByLocal: String = { val n = "local"; n }
      |  def text: String = s + ":" + n
      |}
      |""",
    ide = Seq(
      "def viaThis: Int = this.n | Cannot resolve symbol n",
      "def viaOther(other: Foo): Int = other.n | Cannot resolve symbol n",
      "def sum(other: Foo): Int = n + other.n | Cannot resolve overloaded method 'n'",
      "def sum(other: Foo): Int = n + other.n | Cannot resolve symbol n",
      "def bump: Foo = withN(n + 1) | Cannot resolve overloaded method 'n'",
      "val twice: Int = n * 2 | Cannot resolve overloaded method 'n'",
      "def text: String = s + \":\" + n | Cannot resolve overloaded method 's'",
      "def text: String = s + \":\" + n | Cannot resolve overloaded method 'n'",
    ),
    limitation = Some(Limitations.ParameterAndMember))

  val nestedClass: Sample = Sample("nestedClass",
    """import dataclass.data
      |
      |@data class Foo(n: Int, s: String) {
      |  class Inner {
      |    def bare: Int = n
      |    def qualified: Int = Foo.this.n
      |    def setter: Foo = withN(1)
      |  }
      |  object Nested {
      |    def bare: String = s
      |  }
      |  def closure: () => Int = () => n
      |}
      |""",
    ide = Seq(
      "def qualified: Int = Foo.this.n | Cannot resolve symbol n",
    ),
    limitation = Some(Limitations.ParameterAndMember))

  val implementsInherited: Sample = Sample("implementsInherited",
    """import dataclass.data
      |
      |trait HasN {
      |  def n: Int
      |  def describe: String = "n=" + n
      |}
      |
      |abstract class Base(val id: Long) {
      |  def label: String
      |}
      |
      |@data class Foo(n: Int, label: String) extends Base(0L) with HasN {
      |  def all: String = describe + label + id
      |}
      |
      |object Use {
      |  val h: HasN = Foo(1, "x")
      |  val n: Int = h.n
      |  val label: String = Foo(1, "x").label
      |  val id: Long = Foo(1, "x").id
      |}
      |""",
    ide = Seq(
      "def all: String = describe + label + id | Cannot resolve overloaded method 'label'",
    ),
    limitation = Some(Limitations.ParameterAndMember))

  val generic: Sample = Sample("generic",
    """import dataclass.data
      |
      |@data class Box[T](value: T, tags: List[String] = Nil)
      |
      |object Use {
      |  val box = Box(1)
      |  val value: Int = box.value
      |  val other: Box[Int] = box.withValue(2).withTags(List("a"))
      |  val full: Box[String] = Box("a", List("x"))
      |  val tags: List[String] = full.tags
      |}
      |""")

  val since: Sample = Sample("since",
    """import dataclass._
      |
      |@data class Foo(n: Int, d: Double, @since("1.1") s: String = "", b: Boolean = false)
      |
      |object Use {
      |  val v1 = Foo(1, 2.0)
      |  val v2 = Foo(1, 2.0, "s", true)
      |  val viaNewV1 = new Foo(1, 2.0)
      |  val s: String = v1.s
      |  val b: Boolean = v1.withB(true).b
      |}
      |""")

  val existingCompanion: Sample = Sample("existingCompanion",
    """import dataclass.data
      |
      |@data class Foo(n: Int)
      |
      |object Foo {
      |  val zero: Foo = Foo(0)
      |  def one: Foo = apply(1)
      |  def n(foo: Foo): Int = foo.n
      |}
      |
      |object Use {
      |  val n: Int = Foo.zero.withN(1).n
      |}
      |""")

  val nestedInObject: Sample = Sample("nestedInObject",
    """import dataclass.data
      |
      |object Model {
      |  type Id = Long
      |
      |  @data class User(id: Id, name: String) {
      |    def rename(to: String): User = withName(to)
      |  }
      |
      |  val user = User(1L, "a")
      |  val id: Id = user.id
      |}
      |
      |object Use {
      |  val name: String = Model.user.rename("b").name
      |  val user: Model.User = Model.User(2L, "c")
      |}
      |""")

  val optionSetters: Sample = Sample("optionSetters",
    """import dataclass.data
      |
      |@data(optionSetters = true) class Foo(name: Option[String], n: Int)
      |
      |object Use {
      |  val foo = Foo(None, 1)
      |  val a: Foo = foo.withName("a")
      |  val b: Foo = foo.withName(Some("b"))
      |  val name: Option[String] = a.name
      |}
      |""")

  val noApply: Sample = Sample("noApply",
    """import dataclass.data
      |
      |@data(apply = false) class Foo(n: Int)
      |
      |object Use {
      |  val foo = new Foo(1)
      |  val n: Int = foo.withN(2).n
      |}
      |""")

  val twoParameterLists: Sample = Sample("twoParameterLists",
    """import dataclass.data
      |
      |@data class Foo(n: Int)(s: String) {
      |  def text: String = s * n
      |}
      |
      |object Use {
      |  val foo = Foo(1)("a")
      |  val s: String = foo.s
      |  val updated: Foo = foo.withS("b").withN(2)
      |}
      |""",
    ide = Seq(
      "def text: String = s * n | Cannot resolve overloaded method 's'",
      "def text: String = s * n | Cannot resolve overloaded method 'n'",
    ),
    limitation = Some(Limitations.ParameterAndMember))

  val explicitModifiers: Sample = Sample("explicitModifiers",
    """import dataclass.data
      |
      |@data class Foo(val n: Int, private val secret: String, plain: Boolean) {
      |  def reveal: String = secret
      |  def revealOther(other: Foo): String = other.secret
      |}
      |
      |object Use {
      |  val foo = Foo(1, "x", true)
      |  val n: Int = foo.n
      |  val plain: Boolean = foo.plain
      |  val updated: Foo = foo.withSecret("y")
      |}
      |""")

  // ---------------------------------------------------------------------------------------------
  // scalac rejects
  // ---------------------------------------------------------------------------------------------

  val noCopy: Sample = Sample("noCopy",
    """import dataclass.data
      |
      |@data class Foo(n: Int, s: String)
      |
      |object Use {
      |  val foo = Foo(1, "").copy(n = 2)
      |}
      |""",
    scalac = Some("value copy is not a member of sample_noCopy.Foo"),
    ide = Seq(
      "val foo = Foo(1, \"\").copy(n = 2) | Cannot resolve symbol copy",
      "val foo = Foo(1, \"\").copy(n = 2) | Cannot resolve symbol n",
    ))

  val noUnapply: Sample = Sample("noUnapply",
    """import dataclass.data
      |
      |@data class Foo(n: Int, s: String)
      |
      |object Use {
      |  def n(foo: Foo): Int = foo match { case Foo(n, _) => n }
      |}
      |""",
    scalac = Some("object Foo is not a case class, nor does it have a valid unapply/unapplySeq member"),
    ide = Seq(
      "def n(foo: Foo): Int = foo match { case Foo(n, _) => n } | Cannot resolve symbol Foo",
      "def n(foo: Foo): Int = foo match { case Foo(n, _) => n } | Cannot resolve method Foo.unapply",
    ))

  val isFinal: Sample = Sample("isFinal",
    """import dataclass.data
      |
      |@data class Foo(n: Int, s: String)
      |
      |class Sub extends Foo(1, "") {
      |  def inherited: Int = n
      |}
      |""",
    scalac = Some("illegal inheritance from final class Foo"),
    limitation = Some(Limitations.NoModifiers))

  val fieldIsVal: Sample = Sample("fieldIsVal",
    """import dataclass.data
      |
      |@data class Foo(n: Int, s: String)
      |
      |object Use {
      |  val foo = Foo(1, "")
      |  foo.n = 2
      |}
      |""",
    scalac = Some("reassignment to val"),
    ide = Seq(
      "foo.n = 2 | Reassignment to val",
    ))

  val fieldType: Sample = Sample("fieldType",
    """import dataclass.data
      |
      |@data class Foo(n: Int, s: String)
      |
      |object Use {
      |  val s: String = Foo(1, "").n
      |}
      |""",
    scalac = Some("type mismatch"),
    ide = Seq(
      "val s: String = Foo(1, \"\").n | Expression of type Int doesn't conform to expected type String",
    ))

  val privateField: Sample = Sample("privateField",
    """import dataclass.data
      |
      |@data class Foo(n: Int, private val secret: String)
      |
      |object Use {
      |  val secret = Foo(1, "").secret
      |}
      |""",
    scalac = Some("cannot be accessed"),
    ide = Seq(
      "val secret = Foo(1, \"\").secret | Symbol secret is inaccessible from this place",
    ))

  val applyHasNoDefaults: Sample = Sample("applyHasNoDefaults",
    """import dataclass.data
      |
      |@data class Foo(n: Int = 0, s: String)
      |
      |object Use {
      |  val viaNew = new Foo(s = "")
      |  val viaApply = Foo(s = "")
      |}
      |""",
    scalac = Some("not enough arguments for method apply"),
    ide = Seq(
      "val viaApply = Foo(s = \"\") | Unspecified value parameters: n: Int",
    ))

  val sinceArities: Sample = Sample("sinceArities",
    """import dataclass._
      |
      |@data class Foo(n: Int, d: Double, @since("1.1") s: String = "", b: Boolean = false)
      |
      |object Use {
      |  val viaNew = new Foo(1, 2.0, "s")
      |  val viaApply = Foo(1, 2.0, "s")
      |}
      |""",
    scalac = Some("apply"),
    ide = Seq(
      "val viaApply = Foo(1, 2.0, \"s\") | Cannot resolve overloaded method 'Foo'",
    ))

  val noApplyRejected: Sample = Sample("noApplyRejected",
    """import dataclass.data
      |
      |@data(apply = false) class Foo(n: Int)
      |
      |object Use {
      |  val foo = Foo(1)
      |}
      |""",
    scalac = Some("does not take parameters"),
    ide = Seq(
      "val foo = Foo(1) | 'Foo.type' does not take parameters",
    ))

  val unrelatedAnnotation: Sample = Sample("unrelatedAnnotation",
    """class data extends scala.annotation.StaticAnnotation
      |
      |@data class Foo(n: Int)
      |
      |object Use {
      |  val foo = Foo(1)
      |}
      |""",
    scalac = Some("not found: value Foo"),
    limitation = Some(Limitations.MatchedByName))

  val all: Seq[Sample] = Seq(
    outside, insideBody, nestedClass, implementsInherited, generic, since, existingCompanion, nestedInObject,
    optionSetters, noApply, twoParameterLists, explicitModifiers,
    noCopy, noUnapply, isFinal, fieldIsVal, fieldType, privateField, applyHasNoDefaults, sinceArities, noApplyRejected,
    unrelatedAnnotation,
  )
}
