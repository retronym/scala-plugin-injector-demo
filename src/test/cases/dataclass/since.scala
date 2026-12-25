import dataclass._

@data class Foo(n: Int, d: Double, @since("1.1") s: String = "", b: Boolean = false)

object Use {
  val v1 = Foo(1, 2.0)
  val v2 = Foo(1, 2.0, "s", true)
  val v1_5 = Foo(1, 2.0, "s")  // error
  val viaNewV1 = new Foo(1, 2.0)
  val viaNewV1_5 = new Foo(1, 2.0, "s")  // scalac-only-error: the hook cannot remove the default arguments of the primary constructor
  val s: String = v1.s
  val b: Boolean = v1.withB(true).b
}
