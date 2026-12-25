import dataclass.data

@data class Foo(n: Int, s: String)

object Use {
  val foo = Foo(1, "")
  val copied = foo.copy(n = 2)                              // error: value copy is not a member
  def n(foo: Foo): Int = foo match { case Foo(n, _) => n }  // error: not a case class
  foo.n = 2                                                 // error: reassignment to val
  val s: String = foo.n                                     // error: type mismatch
}
