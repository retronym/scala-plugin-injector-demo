import optimus.graph._
import optimus.platform._
import optimus.platform.storable._

@stored @entity class Animal(@key val name: String, @indexed val city: String, val legs: Int, weight: Double) {
  val sound: String = ""
  private[this] val hidden: Int = 0
}

object Use {
  val companion: KeyedEntityCompanionBase[Animal] = Animal
  val animal = /*<*/Animal.get("rex")/*>: Animal*/
  val maybe = /*<*/Animal.getOption("rex")/*>: Option[Animal]*/
  val key: Key[Animal] = Animal.makeKey("rex")
  val name = /*<*/Animal.name/*>: UniqueIndexPropertyInfo[Animal, String]*/
  val city = /*<*/Animal.city/*>: IndexPropertyInfo[Animal, String]*/
  val legs = /*<*/Animal.legs/*>: ReallyNontweakablePropertyInfo[Animal, Int]*/
  val sound = /*<*/Animal.sound/*>: ReallyNontweakablePropertyInfo[Animal, String]*/
  val viaInfo = /*<*/Animal.name.get("rex")/*>: Animal*/
  val found = /*<*/Animal.city.find("London")/*>: Iterable[Animal]*/
  val wrongKey = Animal.get(1) // error
  val noWeight = Animal.weight // error
  val noHidden = Animal.hidden // error

  /*<*/Animal/*>. get, getOption, makeKey, name, city, legs, apply*/
}
