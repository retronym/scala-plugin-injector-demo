import dataclass.data

@data(optionSetters = true) class Named(name: Option[String], n: Int)

@data(apply = false) class NoApply(n: Int)

object Use {
  val named = Named(None, 1)
  val a: Named = named.withName("a")
  val b: Named = named.withName(Some("b"))
  val name: Option[String] = a.name

  val viaNew = new NoApply(1)
  val n: Int = viaNew.withN(2).n
  val viaApply = NoApply(1)  // error: does not take parameters
}
