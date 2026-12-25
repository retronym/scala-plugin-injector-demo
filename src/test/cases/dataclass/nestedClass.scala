import dataclass.data

@data class Foo(n: Int, s: String) {
  class Inner {
    def bare: Int = n
    def qualified: Int = Foo.this.n  // ide-only-error: the parameter and the injected member are both in scope
    def setter: Foo = withN(1)
  }
  object Nested {
    def bare: String = s
  }
  def closure: () => Int = () => n
}
