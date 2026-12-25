package demo.optimus

import org.jetbrains.plugins.scala.lang.psi.api.base.types.{ScAnnotTypeElement, ScFunctionalTypeElement, ScParameterizedTypeElement, ScParenthesisedTypeElement, ScTupleTypeElement, ScTypeElement}
import com.intellij.psi.PsiElement
import org.jetbrains.plugins.scala.lang.psi.api.base.{ScAnnotation, ScAnnotationsHolder, ScModifierList}
import org.jetbrains.plugins.scala.lang.psi.api.expr.{ScAssignment, ScExpression, ScParenthesisedExpr, ScReferenceExpression, ScThisReference, ScTuple}
import org.jetbrains.plugins.scala.lang.psi.api.statements.params.{ScClassParameter, ScParameter}
import org.jetbrains.plugins.scala.lang.psi.api.statements.{ScFunction, ScFunctionDefinition, ScValue}
import org.jetbrains.plugins.scala.lang.psi.api.toplevel.ScModifierListOwner
import org.jetbrains.plugins.scala.lang.psi.api.toplevel.typedef.{ScClass, ScMember, ScObject, ScTrait, ScTypeDefinition}
import org.jetbrains.plugins.scala.lang.psi.impl.toplevel.typedef.SyntheticMembersInjector

/**
 * Tells the Scala plugin about part of what the Optimus entity compiler plugin
 * (https://github.com/morganstanley/optimus-cirrus, `entityplugin`) adds before and during typer:
 * parents and companions of `@entity`, `@event` and `@embeddable` types, the companion's `apply` and
 * `uniqueInstance`, the property descriptors on the companion, and the `@key` accessors.
 *
 * Like the compiler plugin's own pre-typer phase, it works from syntax alone: annotations are recognised by
 * name, and a member's type is the type written in the source.
 */
final class OptimusInjector extends SyntheticMembersInjector {

  import OptimusInjector._

  override def needsCompanionObject(source: ScTypeDefinition): Boolean = source match {
    case _: ScObject => false
    case Storable(s) => true
    case _           => isEmbeddable(source)
  }

  override def injectSupers(source: ScTypeDefinition): Seq[String] = source match {
    case Storable(s)                     => s.parents
    case _ if isEmbeddable(source)       => Seq(s"$StorablePkg.Embeddable")
    case obj: ScObject =>
      companionClass(obj) match {
        case Some(Storable(s))             => Seq(s.companionParent)
        case Some(c: ScTrait) if isEmbeddable(c) => Seq(s"$StorablePkg.EmbeddableTraitCompanionBase")
        case Some(c) if isEmbeddable(c)    => Seq(s"$StorablePkg.EmbeddableCompanionBase")
        case _                             => Nil
      }
    case _ => Nil
  }

  override def injectFunctions(source: ScTypeDefinition): Seq[String] = source match {
    case obj: ScObject =>
      companionClass(obj) match {
        case Some(Storable(s)) => s.companionInfo ++ s.creationMethods ++ s.keyMethods
        case _                 => Nil
      }
    case _ => asyncLazyVals(source).flatMap { case (name, tpe) =>
      Seq(s"def $name: $tpe = $Rhs", s"def $name$$queued: $GraphPkg.NodeFuture[$tpe] = $Rhs")
    }
  }

  /** A `@key` or `@indexed` def of an entity or event is final. */
  override def rewriteModifiers(owner: ScModifierListOwner, written: ScModifierList): Option[String] = owner match {
    case f: ScFunctionDefinition if (has(f, "key") || has(f, "indexed")) && !written.getText.split("\\s+").contains("final") &&
      Option(f.containingClass).collect { case c: ScTypeDefinition => c }.exists(c => has(c, "entity") || has(c, "event")) =>
      Some((written.getText + " final").trim)
    case _ => None
  }

  /** The primary constructor of an event takes `validTime` after the written parameters. */
  override def rewriteConstructorParameters(source: ScClass): Option[String] = source match {
    case Storable(s) => s.eventPrimaryConstructor
    case _           => None
  }

  /** A descriptor or key accessor stands for the member it describes, a creation method for the constructor. */
  override def sourceElement(source: ScTypeDefinition, injected: ScMember): Option[PsiElement] = {
    val storable = source match {
      case Storable(s)   => Some(s)
      case obj: ScObject => companionClass(obj).collect { case Storable(s) => s }
      case _             => None
    }
    val name = injected match {
      case v: ScValue    => v.declaredNames.headOption
      case f: ScFunction => Some(f.name)
      case _             => None
    }
    for (s <- storable; n <- name; element <- s.sourceOf(n)) yield element
  }

  /** `@async @givenAnyRuntimeEnv val x: T` outside an entity is replaced by `def x: T` and `def x$queued`. */
  override def hiddenMembers(source: ScTypeDefinition): Set[String] = source match {
    case _ if has(source, "entity") => Set.empty
    case _                          => asyncLazyVals(source).map(_._1).toSet
  }

  /**
   * A function type whose result is annotated `@node` is a `NodeFunctionN`, wherever it is written:
   * `(A, B) => R @node`, or `Function2[A, B, R @node]`.
   */
  override def rewriteType(typeElement: ScTypeElement): Option[String] = typeElement match {
    case fn: ScFunctionalTypeElement =>
      fn.returnTypeElement.flatMap(nodeResult).map { result =>
        val params = fn.paramTypeElement match {
          case tuple: ScTupleTypeElement         => tuple.components.map(_.getText)
          case ScParenthesisedTypeElement(inner) => Seq(inner.getText)
          case single if single.getText.replaceAll("\\s", "") == "()" => Nil
          case single                            => Seq(single.getText)
        }
        nodeFunction(params, result)
      }
    case applied: ScParameterizedTypeElement if FunctionN.matches(applied.typeElement.getText) =>
      val arguments = applied.typeArgList.typeArgs
      arguments.lastOption.flatMap(nodeResult).map(nodeFunction(arguments.init.map(_.getText), _))
    case _ => None
  }

  override def injectMembers(source: ScTypeDefinition): Seq[String] = {
    val own = source match {
      case Storable(s) => s.validTime ++ (if (s.isObject) s.propertyInfos(suffix = "_info") else Nil)
      case obj: ScObject =>
        companionClass(obj) match {
          case Some(Storable(s)) => s.propertyInfos(suffix = "") ++ s.keyInfos ++ s.reifiedLambdas
          case _                 => Nil
        }
      case _ => Nil
    }
    own ++ nestedPropertyInfos(source)
  }

  /** `trait f$node` for each `@node(exposeArgTypes = true) def f`. */
  override def injectInners(source: ScTypeDefinition): Seq[String] = source match {
    case Storable(s) => s.nodeTraits
    case _           => Nil
  }
}

object OptimusInjector {

  private val Rhs         = "_root_.scala.Predef.???"
  private val PlatformPkg = "_root_.optimus.platform"
  private val StorablePkg = "_root_.optimus.platform.storable"
  private val GraphPkg    = "_root_.optimus.graph"
  private val Support     = "_root_.optimus.graph.PluginSupport"
  private val Instant     = "_root_.java.time.Instant"
  /** Type parameter standing for a result type that the IDE is left to infer. */
  private val Inferred    = "Inferred$Result"

  /** As the compiler plugin does before namer: the bare name, or the name qualified with `optimus.platform`. */
  private def annotation(owner: ScAnnotationsHolder, name: String): Option[ScAnnotation] =
    owner.annotations.find { a =>
      val text = a.typeElement.getText
      text == name || text == s"optimus.platform.$name" || text == s"_root_.optimus.platform.$name"
    }

  private def has(owner: ScAnnotationsHolder, name: String): Boolean = annotation(owner, name).isDefined

  private def flag(annotation: Option[ScAnnotation], name: String, default: Boolean = false): Boolean =
    annotation.toSeq.flatMap(_.constructorInvocation.args.toSeq.flatMap(_.exprs)).collectFirst {
      case a: ScAssignment if a.leftExpression.getText == name => a.rightExpression.exists(_.getText == "true")
    }.getOrElse(default)

  private def isEmbeddable(source: ScTypeDefinition): Boolean = has(source, "embeddable")

  /** The entities nested in `outer` through objects, each with the path of names that leads to it. */
  private def nestedEntities(outer: ScTypeDefinition, path: Seq[String]): Seq[(ScTypeDefinition, Seq[String])] =
    outer.extendsBlock.members.flatMap {
      case inner: ScTypeDefinition =>
        val self   = if (has(inner, "entity")) Seq((inner, path)) else Nil
        val deeper = inner match {
          case obj: ScObject => nestedEntities(obj, path :+ obj.name)
          case _             => Nil
        }
        self ++ deeper
      case _ => Nil
    }

  /**
   * The compiler plugin keeps the descriptors of a nested entity `Top.I1.I2` on `Top`, named `I1_I2_<member>`,
   * and forwards to them from the companion of `I2`. Here both are plain vals. Only entities nested in objects:
   * for one nested in a class the type of the descriptor would depend on an instance.
   */
  private def nestedPropertyInfos(top: ScTypeDefinition): Seq[String] = top match {
    case obj: ScObject if obj.isTopLevel =>
      nestedEntities(obj, Nil).flatMap { case (entity, path) =>
        // Qualified from the top: in injected text a function or tuple type over a bare member of the class
        // injected into, such as `Inner => R`, is read as `Any => R`.
        val storable = new Storable(entity, isEvent = false, qualifier = (obj.name +: path).map(_ + ".").mkString)
        storable.propertyInfos(suffix = if (storable.isObject) "_info" else "", prefix = (path :+ entity.name).mkString("", "_", "_"))
      }
    case _ => Nil
  }

  private def companionClass(obj: ScObject): Option[ScTypeDefinition] =
    obj.fakeCompanionClassOrCompanionClass match {
      case td: ScTypeDefinition => Some(td)
      case _                    => None
    }

  private def isPrivateThis(member: ScModifierListOwner): Boolean =
    member.getModifierList.getText.replaceAll("\\s", "").contains("private[this]")

  /** Name and written type of each `@async @givenAnyRuntimeEnv val`. */
  private def asyncLazyVals(source: ScTypeDefinition): Seq[(String, String)] =
    source.extendsBlock.members.collect {
      case v: ScValue if has(v, "async") && has(v, "givenAnyRuntimeEnv") =>
        for (name <- v.declaredNames; tpe <- v.typeElement.map(_.getText).toSeq) yield name -> tpe
    }.flatten

  private val FunctionN  = """(?:_root_\.)?(?:scala\.)?Function\d+""".r
  private val NodeSuffix = """@\s*(?:_root_\.)?(?:optimus\.platform\.)?node$""".r

  /** `R` when the type element is `R @node`. */
  private def nodeResult(result: ScTypeElement): Option[String] = result match {
    case annotated: ScAnnotTypeElement if NodeSuffix.findFirstIn(annotated.getText).isDefined =>
      Some(annotated.typeElement.getText)
    case _ => None
  }

  private def nodeFunction(params: Seq[String], result: String): String =
    s"$PlatformPkg.NodeFunction${params.size}[${(params :+ result).mkString(", ")}]"

  /** A val or def written in the body of a storable type, or a `val` constructor parameter. */
  private final case class Member(
    name: String,
    holder: ScAnnotationsHolder with ScModifierListOwner,
    isVal: Boolean,
    isConstructorParam: Boolean,
    paramTypes: Seq[String],
    clauseSizes: Seq[Int],
    resultType: Option[String],
    isGeneric: Boolean,
    body: Option[ScExpression],
  )

  private final case class Parameter(name: String, tpe: String, hasDefault: Boolean)

  private def parameter(p: ScParameter): Parameter = {
    val tpe = p.typeElement.fold("_root_.scala.Any")(_.getText)
    // Not `isDefaultParam`: for a method parameter that looks at the overridden method, which needs the members
    // of the class that are being computed when this runs.
    Parameter(p.name, if (p.isRepeatedParameter) s"$tpe*" else tpe, p.getActualDefaultExpression.isDefined)
  }

  /** An `@entity` class, trait or object, or an `@event` class. */
  private final class Storable(val source: ScTypeDefinition, val isEvent: Boolean, qualifier: String = "") {
    val isObject: Boolean   = source.isInstanceOf[ScObject]
    private val isTrait     = source.isInstanceOf[ScTrait]
    private val isAbstract  = isTrait || source.hasModifierPropertyScala("abstract")
    private val isStored    = isEvent || (has(source, "stored") && !isObject)
    private val clazz       = Some(source).collect { case c: ScClass => c }

    private val typeParams  = source.typeParameters
    /** What a member signature calls the type: `Foo`, or `Foo[A, B]` inside a method that declares `A` and `B`. */
    private val selfType    = qualifier + source.name + (if (typeParams.isEmpty) "" else typeParams.map(_.name).mkString("[", ", ", "]"))
    /** The type argument of descriptors: `Foo`, `Foo[_, _]`, or `Foo.type` for an object. */
    private val entityType  =
      if (isObject) s"$qualifier${source.name}.type"
      else qualifier + source.name + (if (typeParams.isEmpty) "" else typeParams.map(_ => "_").mkString("[", ", ", "]"))
    private val methodTypeParams =
      if (typeParams.isEmpty) ""
      else typeParams.map(_.getText.dropWhile(c => c == '+' || c == '-')).mkString("[", ", ", "]")

    private val constructorParams: Seq[ScClassParameter] =
      clazz.flatMap(_.constructor).toSeq.flatMap(_.parameterList.clauses).flatMap(_.unsafeClassParameters)

    /**
     * A descriptor is a val on the companion, so a type parameter of the class or of the method cannot appear in
     * its type; the compiler plugin puts Any.
     */
    private def erased(tpe: String, methodTypeParams: Set[String] = Set.empty): String =
      (typeParams.map(_.name).toSet ++ methodTypeParams)
        .foldLeft(tpe)((t, p) => t.replaceAll(s"\\b${java.util.regex.Pattern.quote(p)}\\b", "_root_.scala.Any"))

    private val members: Seq[Member] = {
      val fromConstructor = constructorParams.filter(p => p.isVal && !isPrivateThis(p)).map { p =>
        Member(p.name, p, isVal = true, isConstructorParam = true, Nil, Nil, p.typeElement.map(t => erased(t.getText)), isGeneric = false, None)
      }
      val fromBody = source.extendsBlock.members.flatMap {
        case v: ScValue if !isPrivateThis(v) =>
          v.declaredNames.map(Member(_, v, isVal = true, isConstructorParam = false, Nil, Nil, v.typeElement.map(t => erased(t.getText)), isGeneric = false, None))
        case f: ScFunction if !f.isConstructor =>
          val body = Some(f).collect { case d: ScFunctionDefinition => d.body }.flatten
          val own = f.typeParameters.map(_.name).toSet
          Seq(Member(f.name, f, isVal = false, isConstructorParam = false,
            f.paramClauses.clauses.flatMap(_.parameters).map(p => erased(parameter(p).tpe, own)), f.paramClauses.clauses.map(_.parameters.size), f.returnTypeElement.map(r => erased(r.getText, own)),
            f.typeParameters.nonEmpty, body))
        case _ => Nil
      }
      fromConstructor ++ fromBody
    }

    private val keys: Seq[Member] =
      if (isStored && clazz.isDefined) members.filter(m => has(m.holder, "key")) else Nil

    // -- parents ----------------------------------------------------------------------------------

    /**
     * `Entity` and `BusinessEvent` leave members abstract that later compiler phases implement. The platform
     * ships traits for IDE use that implement them, so that a concrete entity is not reported as incomplete.
     */
    def parents: Seq[String] = {
      val contained = if (isEvent && flag(annotation(source, "event"), "contained")) Seq(s"$PlatformPkg.ContainedEvent") else Nil
      val base      = if (isEvent) s"$PlatformPkg.BusinessEvent" else s"$StorablePkg.Entity"
      val ideOnly =
        if (isAbstract) Nil
        else if (isEvent) Seq("_root_.intellij.only.DoNotUseIJCompileTimeEventInjectedImplementation")
        else Seq("_root_.intellij.only.DoNotUseIJCompileTimeEntityInjectedImplementation")
      (base +: contained) ++ ideOnly
    }

    def companionParent: String =
      if (isEvent) s"$StorablePkg.EventCompanionBase[$entityType]"
      else if (keys.nonEmpty) s"$StorablePkg.KeyedEntityCompanionBase[$entityType]"
      else s"$StorablePkg.EntityCompanionBase[$entityType]"

    /** `info` is abstract in the companion's parent until a later compiler phase. */
    def companionInfo: Seq[String] =
      if (isEvent) Seq(s"def info: $StorablePkg.EventInfo = $Rhs", s"final def projected: _root_.scala.Boolean = $Rhs")
      else Seq(s"def info: _root_.optimus.entity.ClassEntityInfo = $Rhs")

    // -- construction -----------------------------------------------------------------------------

    private def constructors: Seq[Seq[(Seq[Parameter], Boolean)]] = clazz.toSeq.flatMap { c =>
      val primary   = c.constructor.map(_.parameterList.clauses.map(cl => (cl.unsafeClassParameters.map(parameter), cl.isImplicit)))
      val auxiliary = c.extendsBlock.members.collect {
        case f: ScFunction if f.isConstructor => f.paramClauses.clauses.map(cl => (cl.parameters.map(parameter), cl.isImplicit))
      }
      primary.toSeq ++ auxiliary
    }

    private val validTimeParam = Parameter("validTime", Instant, hasDefault = true)

    private def clausesText(clauses: Seq[(Seq[Parameter], Boolean)], withDefaults: Boolean): String =
      clauses.map { case (params, isImplicit) =>
        params.map(p => s"${p.name}: ${p.tpe}" + (if (p.hasDefault && withDefaults) s" = $Rhs" else ""))
          .mkString(if (isImplicit) "(implicit " else "(", ", ", ")")
      }.mkString

    /** `apply` and `uniqueInstance` for each constructor of an entity, `uniqueInstance` alone for an event. */
    def creationMethods: Seq[String] =
      if (isAbstract) Nil
      else constructors.flatMap { clauses =>
        val all =
          if (!isEvent) clauses
          else clauses.headOption.map { case (params, isImplicit) => (params :+ validTimeParam, isImplicit) }.toSeq
        val signature = s"$methodTypeParams${clausesText(if (all.isEmpty) Seq((Nil, false)) else all, withDefaults = true)}: $selfType = $Rhs"
        (if (isEvent) Nil else Seq(s"def apply$signature")) :+ s"def uniqueInstance$signature"
      }

    /**
     * The compiler plugin appends `validTime` to the constructor of an event. An event with an auxiliary constructor
     * does not compile (`validTime is already defined`), so there is nothing to do for those.
     */
    def eventPrimaryConstructor: Option[String] =
      if (!isEvent || isAbstract) None
      else clazz.flatMap(_.constructor).map { c =>
        val clauses = c.parameterList.clauses.map(cl => (cl.unsafeClassParameters.map(_.getText), cl.isImplicit))
        val first   = clauses.headOption.filterNot(_._2).fold(Seq.empty[String])(_._1) :+ s"validTime: $Instant = $Rhs"
        val rest    = if (clauses.headOption.exists(!_._2)) clauses.drop(1) else clauses
        first.mkString("(", ", ", ")") + rest.map { case (ps, isImplicit) => ps.mkString(if (isImplicit) "(implicit " else "(", ", ", ")") }.mkString
      }

    def validTime: Seq[String] =
      if (isEvent && !isAbstract) Seq(s"val validTime: $Instant = $Rhs") else Nil

    // -- property descriptors ---------------------------------------------------------------------

    private def isStoredProperty(m: Member): Boolean =
      m.isVal && (isStored || has(m.holder, "stored")) && !has(m.holder, "transient") && !(isEvent && m.name == "validTime")

    private def isNode(m: Member): Boolean = !isEvent && has(m.holder, "node")

    private def descriptorType(m: Member, result: String): Option[String] = {
      val node    = annotation(m.holder, "node")
      val indexed = annotation(m.holder, "indexed")
      val event   = if (isEvent) "Event" else ""
      if (m.isVal && (has(m.holder, "key") || flag(indexed, "unique"))) Some(s"$GraphPkg.${event}UniqueIndexPropertyInfo[$entityType, $result]")
      else if (m.isVal && indexed.isDefined) Some(s"$GraphPkg.${event}IndexPropertyInfo[$entityType, $result]")
      else if (isNode(m)) {
        val hasTweakHandler = !m.isVal && members.exists(_.name == s"${m.name}_:=")
        val tweakable       = flag(node, "tweak") && !hasTweakHandler && !m.isGeneric
        val arguments       = (entityType +: m.paramTypes :+ result).mkString("[", ", ", "]")
        Some(s"$GraphPkg.${if (tweakable) "Twk" else ""}PropertyInfo${m.paramTypes.size}$arguments")
      }
      else if (isStoredProperty(m)) Some(s"$GraphPkg.ReallyNontweakablePropertyInfo[$entityType, $result]")
      else None
    }

    /**
     * One descriptor per `@node` member and per stored val, named after the member.
     *
     * The descriptor's type contains the member's result type. Where that is not written in the source, the
     * injected val has no declared type either, and its body says how the type follows from the member. The IDE
     * types such a body when the val is first used, which is after the members of the companion are known.
     */
    def propertyInfos(suffix: String, prefix: String = ""): Seq[String] =
      members.filter(m => isNode(m) || isStoredProperty(m)).flatMap { m =>
        m.resultType match {
          case Some(written) => descriptorType(m, written).map(tpe => s"val $prefix${m.name}$suffix: $tpe = $Rhs")
          case None =>
            val arguments = m.clauseSizes.map(Seq.fill(_)(Rhs).mkString("(", ", ", ")")).mkString
            descriptorType(m, Inferred).map { tpe =>
              s"val $prefix${m.name}$suffix = { def info[$Inferred](member: $entityType => $Inferred): $tpe = $Rhs; " +
                s"info((entity: $entityType) => entity.${m.name}$arguments) }"
            }
        }
      }

    // -- keys -------------------------------------------------------------------------------------

    private final case class Key(member: Member, components: Seq[(String, String)]) {
      val keyType: String = components.map(_._2) match {
        case Seq()    => "_root_.scala.Unit"
        case Seq(one) => one
        case several  => several.mkString("(", ", ", ")")
      }
      private val arity1 = components.size == 1
      def infoType(unique: Boolean): String = {
        val base    = if (unique) "InferredMetaKey" else "InferredIndexInfo"
        val ops     = if (isEvent) (if (unique) "" else "IndexFindEventOps") else if (unique) "EntityGetOps" else "IndexFindOps"
        val applied = s"$Support.$base${if (arity1) "1" else ""}[$entityType, $keyType]"
        if (ops.isEmpty) applied else s"$applied with $Support.$ops[$entityType, $keyType]"
      }
      def infoName: String = if (member.isVal) s"${member.name}$$keyInfo" else member.name
      def params: String = components.map { case (name, tpe) => s"$name: $tpe" }.mkString("(", ", ", ")")
    }

    private def typeOf(name: String): Option[String] = members.find(m => m.isVal && m.name == name).flatMap(_.resultType)

    /** The parameters of the accessors: the val itself, or the vals that the body of a key def names. */
    private def key(m: Member): Option[Key] = {
      def component(e: ScExpression): Option[String] = e match {
        case r: ScReferenceExpression if r.qualifier.forall(_.isInstanceOf[ScThisReference]) => Some(r.refName)
        case _ => None
      }
      val names: Option[Seq[String]] =
        if (m.isVal) Some(Seq(m.name))
        else m.body.map {
          case p: ScParenthesisedExpr => p.innerElement.getOrElse(p)
          case other                  => other
        }.flatMap {
          case t: ScTuple => Some(t.exprs.flatMap(component)).filter(_.size == t.exprs.size)
          case e          => component(e).map(Seq(_))
        }
      names match {
        case Some(ns) if ns.forall(typeOf(_).isDefined) => Some(Key(m, ns.map(n => n -> typeOf(n).get)))
        case _ => m.resultType.map(tpe => Key(m, Seq(m.name -> tpe)))
      }
    }

    private def indexed: Seq[(Key, Boolean)] =
      if (!isStored || clazz.isEmpty) Nil
      else members.flatMap { m =>
        val index = annotation(m.holder, "indexed")
        if (has(m.holder, "key")) key(m).map(_ -> true)
        else if (index.isDefined) key(m).map(_ -> flag(index, "unique"))
        else None
      }

    /** The index descriptors on the companion; the one for a `@key` also implements the parent's `$keyInfo`. */
    def keyInfos: Seq[String] =
      indexed.map { case (k, unique) => s"val ${k.infoName}: ${k.infoType(unique)} = $Rhs" } ++
        keys.headOption.filterNot(_ => isEvent).flatMap(key).map { k =>
          s"val $$keyInfo: _root_.optimus.entity.IndexInfo[$entityType, ${k.keyType}] = $Rhs"
        }

    /** The written element that the injected member of this name stands for. */
    def sourceOf(injected: String): Option[PsiElement] = injected match {
      case "apply" | "uniqueInstance" => clazz.flatMap(_.constructor)
      case "makeKey" | "get" | "getOption" | "get$queued" | "getOption$queued" | "$keyInfo" |
           "getTyped" | "getOptionTyped" | "getTyped$queued" | "getOptionTyped$queued" => keys.headOption.map(_.holder)
      case other =>
        val name = other.stripSuffix("$keyInfo").stripSuffix("_info").stripSuffix("$reified")
        members.find(_.name == name).map(_.holder)
    }

    def keyMethods: Seq[String] = keys.headOption.flatMap(key).toSeq.flatMap { k =>
      def accessors(name: String, typeParams: String, result: String) = Seq(
        s"def get$name$typeParams${k.params}: $result = $Rhs",
        s"def get$name$$queued$typeParams${k.params}: $GraphPkg.NodeFuture[$result] = $Rhs",
        s"def getOption$name$typeParams${k.params}: _root_.scala.Option[$result] = $Rhs",
        s"def getOption$name$$queued$typeParams${k.params}: $GraphPkg.NodeFuture[_root_.scala.Option[$result]] = $Rhs",
      )
      Seq(s"def makeKey${k.params}: $StorablePkg.Key[$entityType] = $Rhs") ++
        accessors("", "", entityType) ++
        // A generic entity also has accessors that take the type arguments.
        (if (typeParams.isEmpty) Nil else accessors("Typed", methodTypeParams, selfType))
    }

    // -- other members ----------------------------------------------------------------------------

    /** `foo$reified` on the companion for each `@reified def foo`. */
    def reifiedLambdas: Seq[String] =
      members.filter(m => !m.isVal && has(m.holder, "reified"))
        .map(m => s"val ${m.name}$$reified: $PlatformPkg.relational.tree.LambdaElement = $Rhs")

    /** For `@node(exposeArgTypes = true) def f[T](p: P): R`, a trait with the entity and each argument. */
    def nodeTraits: Seq[String] = members.flatMap { m =>
      m.holder match {
        case f: ScFunctionDefinition
            if flag(annotation(f, "node"), "exposeArgTypes") || flag(annotation(f, "async"), "exposeArgTypes") =>
          val typeParams = f.typeParametersClause.fold("")(_.getText)
          val parent     = f.returnTypeElement.fold("")(r => s" extends $GraphPkg.CompletableNode[${r.getText}]")
          val arguments  = f.paramClauses.clauses.flatMap(_.parameters).map(p => s"def ${p.name}: ${parameter(p).tpe}")
          val entity     = if (isObject) s"${source.name}.type" else selfType
          Some(s"trait ${f.name}$$node$typeParams$parent { ${(s"def entity: $entity" +: arguments).mkString("; ")} }")
        case _ => None
      }
    }
  }

  private object Storable {
    def unapply(source: ScTypeDefinition): Option[Storable] =
      if (has(source, "entity")) Some(new Storable(source, isEvent = false))
      else if (has(source, "event") && source.isInstanceOf[ScClass]) Some(new Storable(source, isEvent = true))
      else None
  }
}
