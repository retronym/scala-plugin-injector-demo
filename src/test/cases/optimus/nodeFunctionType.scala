import optimus.graph.NodeFuture
import optimus.platform._

class Runner {
  def run(f: Int => String @node): String = f(1)
  def run0(f: () => String @node): String = f()
  def run2(f: (Int, Long) => String @node): String = f(1, 2L)
  def qualified(f: Int => String @optimus.platform.node): String = f(1)
  def explicit(f: Function1[Int, String @node]): String = f(1)
  def result: Int => String @node = asNode((i: Int) => i.toString)
}

object Use {
  val function: NodeFunction1[Int, String] = asNode((i: Int) => i.toString)
  val runner = new Runner
  val viaParameter = /*<*/runner.run(function)/*>: String*/
  val viaResult = /*<*/runner.result/*>: NodeFunction1[Int, String]*/
  val arity0 = runner.run0(asNode(() => ""))
  val arity2 = runner.run2(asNode((i: Int, l: Long) => ""))
  val queuedApply = /*<*/function.apply$queued(1)/*>: NodeFuture[String]*/
  val viaQualified = runner.qualified(function)
  val viaExplicit = runner.explicit(function)
  val plainFunction = runner.run((i: Int) => i.toString) // error
  val plainFunctionDirect: NodeFunction1[Int, String] = (i: Int) => i.toString // error
}
