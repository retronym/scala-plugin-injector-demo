import dataclass.data

@data class Foo(n: Int, s: String) {
  class Inner {
    def bare: Int = n
    def qualified: Int = Foo.this.n
    def setter: Foo = withN(1)
  }
  object Nested {
    def bare: String = s
  }
  def closure: () => Int = () => n
}
