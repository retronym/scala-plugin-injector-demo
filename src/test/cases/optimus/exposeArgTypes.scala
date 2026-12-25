import optimus.graph.CompletableNode
import optimus.platform._

@entity class Calc(val x: Int) {
  @node(exposeArgTypes = true) def scaled(by: Int, label: String): Int = x * by
  @node def plain(by: Int): Int = x * by
}

object Use {
  def argument(n: Calc#scaled$node): Int = /*<*/n.by/*>: Int*/
  def other(n: Calc#scaled$node): String = n.label
  def entity(n: Calc#scaled$node): Calc = n.entity
  def node(n: Calc#scaled$node): CompletableNode[Int] = n
  def noTrait(n: Calc#plain$node): Int = 0 // error
}
