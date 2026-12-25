import optimus.platform._
import optimus.platform.relational.tree.LambdaElement

@stored @entity class Position(val quantity: Int) {
  @reified def big(limit: Int): Boolean = quantity > limit
  def small(limit: Int): Boolean = quantity < limit
}

object Use {
  val lambda = /*<*/Position.big$reified/*>: LambdaElement*/
  val none = Position.small$reified // error
}
