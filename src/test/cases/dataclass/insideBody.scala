import dataclass.data

@data class Foo(n: Int, s: String) {
  def bare: Int = n
  def viaThis: Int = this.n                // ide-only-error: the parameter and the injected member are both in scope
  def viaOther(other: Foo): Int = other.n  // ide-only-error: same
  def sum(other: Foo): Int = n + other.n   // ide-only-error: same
  def bump: Foo = withN(n + 1)             // ide-only-error: same
  val twice: Int = n * 2                   // ide-only-error: same
  def text: String = s + ":" + n           // ide-only-error: same
  def shadowedByParam(n: String): String = n
  def shadowedByLocal: String = { val n = "local"; n }
  def inferred = /*<*/n/*>: Int; ide: <no type>*/
}
