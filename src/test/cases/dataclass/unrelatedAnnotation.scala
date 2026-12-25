class data extends scala.annotation.StaticAnnotation

@data class Foo(n: Int)

object Use {
  val foo = Foo(1)  // scalac-only-error: the injector matches the annotation by simple name
}
