import optimus.platform._
import optimus.platform.storable._

@entity class Foo(val x: Int, y: String = "") {
  @node def twice: Int = x * 2
  def describe: String = y + twice
}

object Use {
  val foo = /*<*/Foo(1)/*>: Foo*/
  val named = Foo(x = 1, y = "a")
  val unique = /*<*/Foo.uniqueInstance(1, "a")/*>: Foo*/
  val viaNew = new Foo(1)
  val entity: Entity = foo
  val companion: EntityCompanionBase[Foo] = Foo
  val twice = /*<*/foo.twice/*>: Int*/
  val wrong = Foo("a") // error

  /*<*/Foo/*>. apply, uniqueInstance, twice, info*/
}
