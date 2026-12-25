import optimus.platform._
import optimus.platform.storable._

@stored @entity class Account(@key val id: String)

object Account {
  def default: Account = Account("default")
}

object Use {
  val account = /*<*/Account.default/*>: Account*/
  val byKey = /*<*/Account.get("a")/*>: Account*/
  val companion: KeyedEntityCompanionBase[Account] = Account
}
