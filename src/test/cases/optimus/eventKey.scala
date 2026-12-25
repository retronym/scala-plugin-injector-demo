import optimus.graph._
import optimus.platform._

@event class Trade(@key val id: String, @indexed val book: String)

object Use {
  val trade = /*<*/Trade.get("t1")/*>: Trade*/
  val maybe = /*<*/Trade.getOption("t1")/*>: Option[Trade]*/
  val id = /*<*/Trade.id/*>: EventUniqueIndexPropertyInfo[Trade, String]*/
  val book = /*<*/Trade.book/*>: EventIndexPropertyInfo[Trade, String]*/
}
