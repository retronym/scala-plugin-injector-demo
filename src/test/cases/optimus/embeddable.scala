import optimus.platform._
import optimus.platform.storable._

@embeddable case class Money(amount: Int, currency: String)
@embeddable trait Shape
@embeddable case class Circle(radius: Double) extends Shape

object Use {
  val money: Embeddable = Money(1, "USD")
  val companion: EmbeddableCompanionBase = Money
  val shape: Embeddable = Circle(1.0)
  val shapes: EmbeddableTraitCompanionBase = Shape
  val amount = /*<*/Money(1, "USD").amount/*>: Int*/
  val notStorable: Entity = Money(1, "USD") // error
}
