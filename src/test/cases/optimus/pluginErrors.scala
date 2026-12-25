import optimus.platform._

@entity class Generic(val x: Int) {
  @node(tweak = true) def generic[A](a: A): Int = 0 // scalac-only-error: the hook adds members, it cannot report errors
}
