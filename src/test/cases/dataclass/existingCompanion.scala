import dataclass.data

@data class Foo(n: Int)

object Foo {
  val zero: Foo = Foo(0)
  def one: Foo = apply(1)
  def n(foo: Foo): Int = foo.n
}

object Use {
  val n: Int = Foo.zero.withN(1).n
}
