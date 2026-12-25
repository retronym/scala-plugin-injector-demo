import dataclass.data

trait HasN {
  def n: Int
  def describe: String = "n=" + n
}

abstract class Base(val id: Long) {
  def label: String
}

@data class Foo(n: Int, label: String) extends Base(0L) with HasN {
  def all: String = describe + label + id  // ide-only-error: the written parameter and its rewritten copy are both in scope
}

object Use {
  val h: HasN = Foo(1, "x")
  val n: Int = h.n
  val label = /*<*/Foo(1, "x").label/*>: String*/
  val id: Long = Foo(1, "x").id
}
