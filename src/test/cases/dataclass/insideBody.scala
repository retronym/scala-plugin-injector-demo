import dataclass.data

@data class Foo(n: Int, s: String) {
  def bare: Int = n
  def viaThis: Int = this.n
  def viaOther(other: Foo): Int = other.n
  def sum(other: Foo): Int = n + other.n  // ide-only-error: the written parameter and its rewritten copy are both in scope
  def bump: Foo = withN(n + 1)  // ide-only-error: the written parameter and its rewritten copy are both in scope
  val twice: Int = n * 2  // ide-only-error: the written parameter and its rewritten copy are both in scope
  def text: String = s + ":" + n  // ide-only-error: the written parameter and its rewritten copy are both in scope
  def shadowedByParam(n: String): String = n
  def shadowedByLocal: String = { val n = "local"; n }
  def inferred = /*<*/n/*>: Int; ide: <no type>*/
}
