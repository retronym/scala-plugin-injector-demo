import optimus.graph._
import optimus.platform._

@stored @entity class Cell[A](@key val id: String, val a: A, val as: List[A]) {
  @node def same(x: A): A = x
}

object Use {
  val typed = /*<*/Cell.getTyped[Int]("x")/*>: Cell[Int]*/
  val optional = /*<*/Cell.getOptionTyped[Int]("x")/*>: Option[Cell[Int]]*/
  val untyped: Cell[_] = Cell.get("x")
  val ofTypeParameter = /*<*/Cell.a/*>: ReallyNontweakablePropertyInfo[Cell[_], Any]*/
  val insideList = /*<*/Cell.as/*>: ReallyNontweakablePropertyInfo[Cell[_], List[Any]]*/
  val ofNode = /*<*/Cell.same/*>: PropertyInfo1[Cell[_], Any, Any]*/
  val wrongKey = Cell.getTyped[Int](1) // error
}
