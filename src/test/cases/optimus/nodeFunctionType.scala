import optimus.platform._

class Runner {
  def run(f: Int => String @node): String = f(1)
}

object Use {
  val function: NodeFunction1[Int, String] = asNode((i: Int) => i.toString)
  val result = new Runner().run(function) // ide-only-error: the parameter type is not rewritten to NodeFunction1
}
