import dataclass.data

@data class Foo(n: Int, s: String) {
  def bare: Int = n
  def viaThis: Int = this.n
  def viaOther(other: Foo): Int = other.n
  def sum(other: Foo): Int = n + other.n
  def bump: Foo = withN(n + 1)
  val twice: Int = n * 2
  def text: String = s + ":" + n
  def shadowedByParam(n: String): String = n
  def shadowedByLocal: String = { val n = "local"; n }
  def inferred = /*<*/n/*>: Int*/
}
