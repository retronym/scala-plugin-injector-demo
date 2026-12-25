package demo.dataclass

import com.intellij.psi.PsiElement
import org.jetbrains.plugins.scala.lang.psi.api.base.{ScAnnotation, ScModifierList}
import org.jetbrains.plugins.scala.lang.psi.api.statements.ScFunction
import org.jetbrains.plugins.scala.lang.psi.api.toplevel.ScModifierListOwner
import org.jetbrains.plugins.scala.lang.psi.api.expr.ScAssignment
import org.jetbrains.plugins.scala.lang.psi.api.statements.params.{ScClassParameter, ScParameterClause}
import org.jetbrains.plugins.scala.lang.psi.api.toplevel.typedef.{ScClass, ScMember, ScObject, ScTypeDefinition}
import org.jetbrains.plugins.scala.lang.psi.impl.toplevel.typedef.SyntheticMembersInjector

/**
 * Tells the Scala plugin what `@dataclass.data` (https://github.com/retronym/data-class) adds to a class.
 *
 * Everything here is derived from source text and PSI structure alone. An injector runs while the members
 * of the class are being computed, so resolving a reference or asking for a type from here can re-enter
 * that computation.
 */
final class DataClassInjector extends SyntheticMembersInjector {

  import DataClassInjector._

  override def needsCompanionObject(source: ScTypeDefinition): Boolean =
    DataClass.unapply(source).isDefined

  override def injectSupers(source: ScTypeDefinition): Seq[String] = source match {
    case DataClass(_) => Seq("_root_.scala.Product", "_root_.scala.Serializable")
    case _            => Nil
  }

  /** A constructor parameter without `val` becomes a public `val`, as in a case class. */
  override def promotedParameters(source: ScClass): Set[String] = source match {
    case DataClass(dc) if FieldsAs == "promote" => dc.plainParams.map(_.name).toSet
    case _                                      => Set.empty
  }

  override def injectMembers(source: ScTypeDefinition): Seq[String] = source match {
    case DataClass(dc) if FieldsAs == "val" => dc.plainParams.map(p => s"val ${p.name}: ${fieldType(p)} = $Rhs")
    case _                                  => Nil
  }

  /** The class is final. */
  override def rewriteModifiers(owner: ScModifierListOwner, written: ScModifierList): Option[String] = owner match {
    case DataClass(_) if !written.getText.split("\\s+").contains("final") => Some((written.getText + " final").trim)
    case _ => None
  }

  /** The primary constructor has no default arguments; shorter argument lists go to the constructors injected below. */
  override def rewriteConstructorParameters(source: ScClass): Option[String] = source match {
    case DataClass(dc) => Some(dc.constructorWithoutDefaults)
    case _             => None
  }

  /** A setter stands for the parameter it sets, and `apply` for the constructor. */
  override def sourceElement(source: ScTypeDefinition, injected: ScMember): Option[PsiElement] = (source, injected) match {
    case (DataClass(dc), f: ScFunction) if !f.isConstructor => dc.setterTarget(f.name)
    case (obj: ScObject, f: ScFunction) if f.name == "apply" =>
      obj.fakeCompanionClassOrCompanionClass match {
        case DataClass(dc) => dc.constructor
        case _             => None
      }
    case _ => None
  }

  override def injectFunctions(source: ScTypeDefinition): Seq[String] = source match {
    case DataClass(dc) =>
      val fields = if (FieldsAs == "def") dc.plainParams.map(p => s"def ${p.name}: ${fieldType(p)} = $Rhs") else Nil
      fields ++ dc.setters ++ dc.productMembers ++ dc.shorterConstructors
    case obj: ScObject =>
      obj.fakeCompanionClassOrCompanionClass match {
        case DataClass(dc) if dc.generatesApply => dc.applyMethods
        case _                                  => Nil
      }
    case _ => Nil
  }
}

object DataClassInjector {

  private val Rhs = "_root_.scala.Predef.???"

  /**
   * How a plain constructor parameter is surfaced as a member: "promote" (through `promotedParameters`, which
   * the released Scala plugin does not have), "val" (through `injectMembers`), "def" (through `injectFunctions`)
   * or "none". The tests run against "promote"; the others exist to compare what each entry point can express.
   */
  private[dataclass] val FieldsAsProperty = "demo.dataclass.fields"

  private def FieldsAs: String = System.getProperty(FieldsAsProperty, "promote")

  private final class DataClass(clazz: ScClass, annotation: ScAnnotation) {
    private val clauses: Seq[ScParameterClause] =
      clazz.constructor.toSeq.flatMap(_.parameterList.clauses)

    private val firstClause: Seq[ScClassParameter] =
      clauses.headOption.toSeq.flatMap(_.unsafeClassParameters)

    private val allParams: Seq[ScClassParameter] = clauses.flatMap(_.unsafeClassParameters)

    val plainParams: Seq[ScClassParameter] = allParams.filterNot(p => p.isVal || p.isVar)

    private def option(name: String, default: Boolean): Boolean =
      annotation.constructorInvocation.args.toSeq.flatMap(_.exprs).collectFirst {
        case a: ScAssignment if a.leftExpression.getText == name => a.rightExpression.exists(_.getText == "true")
      }.getOrElse(default)

    def constructor: Option[PsiElement] = clazz.constructor

    def setterTarget(setter: String): Option[PsiElement] =
      allParams.find(p => s"with${p.name.capitalize}" == setter)

    private def clauseText(clause: ScParameterClause): String =
      clause.unsafeClassParameters.map(p => s"${p.name}: ${paramType(p)}")
        .mkString(if (clause.isImplicit) "(implicit " else "(", ", ", ")")

    def constructorWithoutDefaults: String = clauses.map(clauseText).mkString

    /** One constructor per shorter argument list that `@data` keeps valid, as for `apply`. */
    def shorterConstructors: Seq[String] = splits.filter(_ < firstClause.size).map { n =>
      val head      = firstClause.take(n).map(p => s"${p.name}: ${paramType(p)}").mkString("(", ", ", ")")
      val arguments = (firstClause.take(n).map(_.name) ++ Seq.fill(firstClause.size - n)(Rhs)).mkString("(", ", ", ")")
      val tail      = clauses.drop(1)
      s"def this$head${tail.map(clauseText).mkString} = this$arguments${tail.map(_.unsafeClassParameters.map(_.name).mkString("(", ", ", ")")).mkString}"
    }

    def generatesApply: Boolean = option("apply", default = true)

    private val typeParamNames = clazz.typeParameters.map(_.name)
    private val selfType       = clazz.name + (if (typeParamNames.isEmpty) "" else typeParamNames.mkString("[", ", ", "]"))

    def setters: Seq[String] = {
      val optionSetters = option("optionSetters", default = false)
      allParams.flatMap { p =>
        val setter = s"with${p.name.capitalize}"
        val unwrapped =
          if (optionSetters) OptionOf.findFirstMatchIn(fieldType(p)).map(_.group(1)).toSeq else Nil
        (fieldType(p) +: unwrapped).map(tpe => s"def $setter(${p.name}: $tpe): $selfType = $Rhs")
      }
    }

    /**
     * `Product` arrives through `injectSupers` with its abstract members, so the class needs their
     * implementations too, or it is reported as neither abstract nor complete.
     */
    def productMembers: Seq[String] = {
      val canEqual =
        if (clazz.functions.exists(_.name == "canEqual")) Nil
        else Seq(s"override def canEqual(obj: _root_.scala.Any): _root_.scala.Boolean = $Rhs")
      canEqual ++ Seq(
        s"override def productArity: _root_.scala.Int = $Rhs",
        s"override def productElement(n: _root_.scala.Int): _root_.scala.Any = $Rhs",
      )
    }

    /**
     * Lengths of the prefixes of the first parameter list that get an `apply` overload: the whole list,
     * the prefix before the trailing run of defaulted parameters, and the prefix before each `@since`.
     */
    private def splits: Seq[Int] = {
      val trailingDefaults = firstClause.reverse.takeWhile(_.isDefaultParam).size
      val allDefaulted     = if (trailingDefaults > 0) Seq(firstClause.size - trailingDefaults) else Nil
      val since            = firstClause.zipWithIndex.collect { case (p, i) if hasSince(p) => i }
      (Seq(firstClause.size) ++ allDefaulted ++ since).distinct.sorted
    }

    def applyMethods: Seq[String] = {
      val typeParams =
        if (typeParamNames.isEmpty) ""
        else clazz.typeParameters.map(_.getText.dropWhile(c => c == '+' || c == '-')).mkString("[", ", ", "]")
      val tail = clauses.drop(1).map { clause =>
        val params = clause.unsafeClassParameters.map { p =>
          s"${p.name}: ${paramType(p)}" + (if (p.isDefaultParam) s" = $Rhs" else "")
        }
        (if (clause.isImplicit) "(implicit " else "(") + params.mkString(", ") + ")"
      }.mkString
      splits.map { n =>
        val head = firstClause.take(n).map(p => s"${p.name}: ${paramType(p)}").mkString("(", ", ", ")")
        s"def apply$typeParams$head$tail: $selfType = $Rhs"
      }
    }
  }

  private object DataClass {
    def unapply(source: AnyRef): Option[DataClass] = source match {
      case clazz: ScClass =>
        // `findAnnotationNoAliases` compares simple names, so it does not need to resolve the annotation.
        clazz.findAnnotationNoAliases("dataclass.data") match {
          case a: ScAnnotation => Some(new DataClass(clazz, a))
          case _               => None
        }
      case _ => None
    }
  }

  private val OptionOf = """^(?:_root_\.)?(?:scala\.)?Option\[(.*)]$""".r

  private def hasSince(p: ScClassParameter): Boolean =
    p.annotations.exists(_.typeElement.getText.split('.').last == "since")

  private def paramType(p: ScClassParameter): String = {
    val tpe = p.typeElement.fold("_root_.scala.Any")(_.getText)
    if (p.isRepeatedParameter) s"$tpe*" else tpe
  }

  private def fieldType(p: ScClassParameter): String = {
    val tpe = p.typeElement.fold("_root_.scala.Any")(_.getText)
    if (p.isRepeatedParameter) s"_root_.scala.collection.immutable.Seq[$tpe]" else tpe
  }
}
