import optimus.graph._
import optimus.platform._

@entity class Calc(val x: Int) {
  @node def twice = x * 2
  @node(tweak = true) def scaled(by: Double)(offset: Int) = x * by + offset
  @node val label = "calc"
  @node def viaCompanion = Calc.twice
  @node def viaViaCompanion = Calc.viaCompanion
}

@stored @entity class Stored(val id: Int) {
  val name = "s"
}

@entity object Registry {
  @node def size = 0
}

object Use {
  val twice = /*<*/Calc.twice/*>: PropertyInfo0[Calc, Int]*/
  val scaled = /*<*/Calc.scaled/*>: TwkPropertyInfo2[Calc, Double, Int, Double]*/
  val label = /*<*/Calc.label/*>: PropertyInfo0[Calc, String]*/
  val viaCompanion = /*<*/Calc.viaCompanion/*>: PropertyInfo0[Calc, PropertyInfo0[Calc, Int]]*/
  val viaViaCompanion = /*<*/Calc.viaViaCompanion/*>: PropertyInfo0[Calc, PropertyInfo0[Calc, PropertyInfo0[Calc, Int]]]*/
  val name = /*<*/Stored.name/*>: ReallyNontweakablePropertyInfo[Stored, String]*/
  val size = /*<*/Registry.size_info/*>: PropertyInfo0[Registry.type, Int]*/
}
