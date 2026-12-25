import dataclass.data

@data class Foo(n: Int)(s: String) {
  def text: String = s * n  // ide-only-error: the written parameter and its rewritten copy are both in scope
}

object Use {
  val foo = Foo(1)("a")
  val s: String = foo.s
  val updated: Foo = foo.withS("b").withN(2)
}
