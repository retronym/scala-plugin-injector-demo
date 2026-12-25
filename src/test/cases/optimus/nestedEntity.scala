import optimus.graph._
import optimus.platform._

object Outer {
  @entity class Inner(val x: Int) {
    @node def twice: Int = x * 2
  }
}

object Use {
  val inner = /*<*/Outer.Inner(1)/*>: Outer.Inner*/
  val viaCompanion = /*<*/Outer.Inner.twice/*>: PropertyInfo0[Outer.Inner, Int]*/
  val viaOutermost = Outer.Inner_twice // ide-only-error: not implemented in this demo
}
