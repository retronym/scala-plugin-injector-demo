import java.time.Instant
import optimus.graph._
import optimus.platform._
import optimus.platform.storable._

@event class Happened(val what: String, n: Int = 1) {
  def shout: String = what.toUpperCase
  def twice: Int = n * 2 // ide-only-error: the written parameter and its rewritten copy are both in scope
}

object Use {
  val now: Instant = Instant.now()
  val event = /*<*/Happened.uniqueInstance("w")/*>: Happened*/
  val timed = Happened.uniqueInstance("w", 1, now)
  val named = Happened.uniqueInstance("w", validTime = now)
  val businessEvent: BusinessEvent = event
  val companion: EventCompanionBase[Happened] = Happened
  val validTime = /*<*/event.validTime/*>: Instant*/
  val what = /*<*/Happened.what/*>: ReallyNontweakablePropertyInfo[Happened, String]*/
  val viaNew = new Happened("w")
  val viaNewTimed = new Happened("w", 1, now)
  val viaNewNamed = new Happened("w", validTime = now)
  val tooMany = new Happened("w", 1, now, now) // error
  val wrongType = new Happened("w", 1, 2) // error
  val noApply = Happened("w") // error

  /*<*/Happened/*>. uniqueInstance, what, !apply, !n, !validTime*/
}
