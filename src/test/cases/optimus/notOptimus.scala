class entity extends scala.annotation.StaticAnnotation

@other.entity class Plain(val x: Int)

package other {
  class entity extends scala.annotation.StaticAnnotation
}

object Use {
  val noCompanion = Plain(1) // error
}
