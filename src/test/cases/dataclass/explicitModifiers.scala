import dataclass.data

@data class Foo(val n: Int, private val secret: String, plain: Boolean) {
  def reveal: String = secret
  def revealOther(other: Foo): String = other.secret
}

object Use {
  val foo = Foo(1, "x", true)
  val n: Int = foo.n
  val plain: Boolean = foo.plain
  val updated: Foo = foo.withSecret("y")
  val secret = foo.secret  // error: cannot be accessed
}
