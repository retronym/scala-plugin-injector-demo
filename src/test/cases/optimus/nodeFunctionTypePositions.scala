import optimus.platform._

object Positions {
  type Pricer = Int => Double @node
  type Curried = Int => String => Double @node

  val asVal: Int => String @node = asNode((i: Int) => i.toString)
  var asVar: Pricer = asNode((i: Int) => 1.0)
  val inList: List[Int => String @node] = List(asVal)
  val inOption: Option[(Int, Int) => String @node] = None
  val inTuple: (Int => String @node, Int) = (asVal, 1)
  val curried: Curried = (i: Int) => asNode((s: String) => 1.0)
  val takesNodeFunction: (Int => String @node) => Int = f => f(1).length
  def generic[A](f: A => A @node, a: A): A = f(a)
  class Holder(val f: Int => String @node)
}

object Use {
  import Positions._
  val fromVal = /*<*/asVal/*>: NodeFunction1[Int, String]*/
  val fromAlias: NodeFunction1[Int, Double] = asVar
  val head = /*<*/inList.head/*>: NodeFunction1[Int, String]*/
  val optional = /*<*/inOption.get/*>: NodeFunction2[Int, Int, String]*/
  val first = /*<*/inTuple._1/*>: NodeFunction1[Int, String]*/
  val inner = /*<*/curried(1)/*>: NodeFunction1[String, Double]*/
  val applied = /*<*/takesNodeFunction(asVal)/*>: Int*/
  val viaGeneric = /*<*/generic(asNode((i: Int) => i), 1)/*>: Int*/
  val member = /*<*/new Holder(asVal).f/*>: NodeFunction1[Int, String]*/
  val notAFunction: Int => String = asVal // error
  val notANodeFunction: Pricer = (i: Int) => 1.0 // error
}
