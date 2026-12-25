import dataclass.data

@data class Foo(n: Int, s: String)

class Sub extends Foo(1, "")  // error
