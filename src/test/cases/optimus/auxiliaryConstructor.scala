import optimus.platform._

@entity class Range(val from: Int, val to: Int) {
  def this(to: Int) = this(0, to)
}

object Use {
  val full = /*<*/Range(1, 2)/*>: Range*/
  val short = /*<*/Range(2)/*>: Range*/
  val unique = Range.uniqueInstance(2)
  val wrong = Range(1, 2, 3) // error
}
