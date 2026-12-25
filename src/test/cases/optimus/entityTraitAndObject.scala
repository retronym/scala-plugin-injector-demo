import optimus.graph._
import optimus.platform._
import optimus.platform.storable._

@entity trait Named {
  @node def name: String
}

@entity abstract class Base(val id: Int)

@entity class Impl(id: Int, val name: String) extends Base(id) with Named

@entity object Registry {
  @node def size: Int = 0
}

object Use {
  val named: Entity = Impl(1, "a")
  val companion: EntityCompanionBase[Named] = Named
  val name = /*<*/Named.name/*>: PropertyInfo0[Named, String]*/
  val registry: Entity = Registry
  val size = /*<*/Registry.size_info/*>: PropertyInfo0[Registry.type, Int]*/
  val noApply = Base(1) // error

  /*<*/Named/*>. name, !apply, !uniqueInstance*/
}
