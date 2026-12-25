import dataclass.data

@data class Box[T](value: T, tags: List[String] = Nil)

object Use {
  val box = /*<*/Box(1)/*>: Box[Int]*/
  val value = /*<*/box.value/*>: Int*/
  val other = /*<*/box.withValue(2).withTags(List("a"))/*>: Box[Int]*/
  val full: Box[String] = Box("a", List("x"))
  val tags: List[String] = full.tags
}
