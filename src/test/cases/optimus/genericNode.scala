import optimus.graph._
import optimus.platform._

@entity class Generic(val x: Int) {
  @node def generic[A](a: A, n: Int): Int = n
  @node def listed[A](as: List[A]): Int = as.size
}

object Use {
  val erased = /*<*/Generic.generic/*>: PropertyInfo2[Generic, Any, Int, Int]*/
  val erasedInside = /*<*/Generic.listed/*>: PropertyInfo1[Generic, List[Any], Int]*/
}
