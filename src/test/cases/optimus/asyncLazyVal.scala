import optimus.graph.NodeFuture
import optimus.platform._

class Service {
  @async @givenAnyRuntimeEnv val config: String = "c"
  def inside: Int = config.length
  def insideQueued: NodeFuture[String] = config$queued
}

object Use {
  val service = new Service
  val config = /*<*/service.config/*>: String*/
  val queued = /*<*/service.config$queued/*>: NodeFuture[String]*/
  def stablePath(s: Service): s.config.type = s.config // error

  /*<*/service/*>. config, config$queued, inside*/
}
