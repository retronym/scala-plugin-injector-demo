import optimus.graph.NodeFuture
import optimus.platform._

class Service {
  @async @givenAnyRuntimeEnv val config: String = "c"
}

object Use {
  val service = new Service
  val config = /*<*/service.config/*>: String*/
  val queued = /*<*/service.config$queued/*>: NodeFuture[String]*/
}
