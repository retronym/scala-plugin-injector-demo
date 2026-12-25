import optimus.graph._
import optimus.platform._

object Outer {
  @entity class Inner(val x: Int) {
    @node def twice: Int = x * 2
    @node def inferred = x * 2
  }
  object Mid {
    @entity class Leaf(val y: String) {
      @node def size: Int = y.length
    }
    @entity object Single {
      @node def one: Int = 1
    }
  }
}

object Use {
  val inner = /*<*/Outer.Inner(1)/*>: Outer.Inner*/
  val viaCompanion = /*<*/Outer.Inner.twice/*>: PropertyInfo0[Outer.Inner, Int]*/
  val viaOutermost = /*<*/Outer.Inner_twice/*>: PropertyInfo0[Outer.Inner, Int]*/
  val inferredViaOutermost = /*<*/Outer.Inner_inferred/*>: PropertyInfo0[Outer.Inner, Int]*/
  val deeper = /*<*/Outer.Mid_Leaf_size/*>: PropertyInfo0[Outer.Mid.Leaf, Int]*/
  val deeperViaCompanion = /*<*/Outer.Mid.Leaf.size/*>: PropertyInfo0[Outer.Mid.Leaf, Int]*/
  val ofObject = /*<*/Outer.Mid_Single_one_info/*>: PropertyInfo0[Outer.Mid.Single.type, Int]*/
  val ofObjectDirect = /*<*/Outer.Mid.Single.one_info/*>: PropertyInfo0[Outer.Mid.Single.type, Int]*/
  val notOnMid = Outer.Mid.Leaf_size // error
}
