import optimus.platform._
import optimus.platform.storable._

@entity class Box[+A, B <: AnyRef](val a: A, val b: B)(implicit ordering: Ordering[B])

object Use {
  val box = /*<*/Box(1, "b")/*>: Box[Int, String]*/
  val unique = /*<*/Box.uniqueInstance[Any, String](1, "b")/*>: Box[Any, String]*/
  val entity: Entity = box
  val badBound = Box[Int, Int](1, 2) // error
}
