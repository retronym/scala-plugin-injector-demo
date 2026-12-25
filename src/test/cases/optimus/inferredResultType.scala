import optimus.platform._

@entity class Calc(val x: Int) {
  @node def twice = x * 2
}

object Use {
  val info = Calc.twice // ide-only-error: no descriptor for a member whose type is not written
}
