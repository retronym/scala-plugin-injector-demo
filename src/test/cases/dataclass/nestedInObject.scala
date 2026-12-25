import dataclass.data

object Model {
  type Id = Long

  @data class User(id: Id, name: String) {
    def rename(to: String): User = withName(to)
  }

  val user = User(1L, "a")
  val id: Id = user.id
}

object Use {
  val name: String = Model.user.rename("b").name
  val user: Model.User = Model.User(2L, "c")
}
