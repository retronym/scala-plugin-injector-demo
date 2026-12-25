import optimus.platform._

@event class Moved(val from: String, val to: String) {
  def this(place: String) = this(place, place) // scalac-only-error: the hook adds members, it cannot report errors
}
