import optimus.graph.PluginSupport._
import optimus.platform._

@stored @entity class Person(val first: String, val last: String, val age: Int) {
  @key def fullName = (first, last)
  @indexed def byAge = age
}

object Use {
  val person = /*<*/Person.get("a", "b")/*>: Person*/
  val maybe = /*<*/Person.getOption(first = "a", last = "b")/*>: Option[Person]*/
  val info = /*<*/Person.fullName/*>: InferredMetaKey[Person, (String, String)] with EntityGetOps[Person, (String, String)]*/
  val viaInfo = /*<*/Person.fullName.get(("a", "b"))/*>: Person*/
  val index = /*<*/Person.byAge/*>: InferredIndexInfo1[Person, Int] with IndexFindOps[Person, Int]*/
  val wrong = Person.get("a") // error
}
