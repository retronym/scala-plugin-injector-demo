import dataclass.data

@data class Foo(n: Int = 0, s: String)

object Use {
  val viaNew = new Foo(s = "")  // error
  val viaApply = Foo(s = "")  // error: not enough arguments for method apply
}
