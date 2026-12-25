import optimus.graph._
import optimus.platform._

@entity class Pricer(val notional: Double) {
  @node def price: Double = notional
  @node(tweak = true) def rate(tenor: Int): Double = 0.0
  @node(tweak = true) val spread: Double = 0.0
  @node(tweak = true) def handled: Int = 0
  def handled_:=(value: Int): Seq[Tweak] = Nil
  def plain: Int = 0
}

object Use {
  val price = /*<*/Pricer.price/*>: PropertyInfo0[Pricer, Double]*/
  val rate = /*<*/Pricer.rate/*>: TwkPropertyInfo1[Pricer, Int, Double]*/
  val spread = /*<*/Pricer.spread/*>: TwkPropertyInfo0[Pricer, Double]*/
  val handled = /*<*/Pricer.handled/*>: PropertyInfo0[Pricer, Int]*/
  val tweak = /*<*/Pricer.spread := 1.0/*>: PropertyTweak[Pricer, Pricer => Boolean]*/
  val instanceTweak: Tweak = Pricer(1.0).spread := 2.0
  val notStored = Pricer.notional // error
  val notANode = Pricer.plain // error
}
