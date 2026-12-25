import optimus.platform._

@stored @entity class Animal(@key val name: String, val legs: Int) {
  @indexed def size: Int = legs
  @node def plain: Int = 1
}

@stored @entity class Dog(n: String) extends Animal(n, 4) {
  override def size: Int = 0 // ide-only-error: scalac reports it in refchecks, the cases stop after typer
  override def plain: Int = 2
}
