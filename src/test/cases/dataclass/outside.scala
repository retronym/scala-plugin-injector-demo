import dataclass.data

@data class Foo(n: Int, s: String)

object Use {
  val foo = /*<*/Foo(1, "")/*>: Foo*/
  val viaNew = new Foo(1, "")
  val named = Foo(n = 1, s = "")
  val n = /*<*/foo.n/*>: Int*/
  val s: String = foo.s
  val updated = /*<*/foo.withN(2).withS("a")/*>: Foo*/
  val product: Product = foo
  val serializable: java.io.Serializable = foo
  val arity: Int = foo.productArity
  val element: Any = foo.productElement(0)
  val same: Boolean = foo == updated
  def byType(x: Any): Int = x match { case f: Foo => f.n; case _ => 0 }

  /*<*/foo/*>. n, s, withN, withS, productArity, !copy*/
  /*<*/Foo/*>. apply, !unapply*/
}
