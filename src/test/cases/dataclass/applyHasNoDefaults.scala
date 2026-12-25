import dataclass.data

@data class Foo(n: Int = 0, s: String)

object Use {
  val viaNew = new Foo(s = "")  // scalac-only-error: the hook cannot remove the default arguments of the primary constructor
  val viaApply = Foo(s = "")  // error: not enough arguments for method apply
}
