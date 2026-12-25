// Minimal stand-ins for the Optimus platform types that the entity plugin's generated members refer to.
// Names, type parameters and user-visible members follow optimus-cirrus; everything else is left out.

package optimus.entity {
  import optimus.platform.storable.{Key, Storable}

  trait StorableInfo
  abstract class EntityInfo extends StorableInfo
  class ClassEntityInfo extends EntityInfo

  abstract class IndexInfo[A <: Storable, K] {
    type PropType = K
    def makeKey(p: K): Key[A] = ???
  }
}

package optimus.platform.storable {
  import optimus.entity._

  class EntityReference
  class EventInfo extends StorableInfo

  trait Storable {
    type InfoType <: StorableInfo
    def $info: InfoType
    def dal$isTemporary: Boolean
  }

  trait Entity extends Storable with Serializable {
    type InfoType = EntityInfo
    override def $info: EntityInfo
    def dal$entityRef: EntityReference
    def mkUnique(): Unit = {}
  }

  trait Embeddable

  trait StorableCompanionBase[T <: Storable] { def info: StorableInfo }
  trait EntityCompanionBase[T <: Entity] extends StorableCompanionBase[T] { def info: ClassEntityInfo }
  trait KeyedEntityCompanionBase[T <: Entity] extends EntityCompanionBase[T] {
    val $keyInfo: IndexInfo[T, _]
  }
  abstract class KeyedEntityCompanionCls[T <: Entity] extends KeyedEntityCompanionBase[T]
  trait EventCompanionBase[T <: optimus.platform.BusinessEvent] extends StorableCompanionBase[T] { def info: EventInfo }

  trait EmbeddableCompanionBase { def shapeName: String = ??? }
  trait EmbeddableTraitCompanionBase { def subtypeSimpleNameToClass: Map[String, Class[Embeddable]] = ??? }

  abstract class Key[A <: Storable]
}

package optimus.platform {
  import scala.annotation.StaticAnnotation
  import optimus.graph._
  import optimus.platform.storable._

  // entity, event, embeddable, node, async, indexed and stored are Java annotations, as in the real platform.
  @scala.annotation.meta.getter class key extends StaticAnnotation
  class impure extends StaticAnnotation
  class givenAnyRuntimeEnv extends StaticAnnotation
  class job extends StaticAnnotation
  class recursive extends StaticAnnotation
  class asyncAlwaysUnique extends StaticAnnotation
  class siRhs extends StaticAnnotation
  class givenRuntimeEnv extends StaticAnnotation
  class stable extends StaticAnnotation
  class notPartOfIdentity extends StaticAnnotation
  class nodeDebug extends StaticAnnotation
  class backed extends StaticAnnotation
  class entersGraph extends StaticAnnotation
  class asyncOff extends StaticAnnotation
  class aspirationallyimpure extends StaticAnnotation
  class upcastingTarget extends StaticAnnotation
  class meta extends StaticAnnotation

  trait BusinessEvent extends Storable {
    type InfoType = EventInfo
    override def $info: EventInfo
    def validTime: java.time.Instant
    def cmid: Option[String]
    final override def dal$isTemporary: Boolean = false
  }
  trait ContainedEvent

  class Tweak
  class PropertyTweak[E, WhenT <: AnyRef] extends Tweak

  // Two abstract methods each, as in the platform, so a function literal does not convert to one.
  trait NodeFunction0[+R] { def apply(): R; def apply$queued(): NodeFuture[R] }
  trait NodeFunction1[-T1, +R] { def apply(v1: T1): R; def apply$queued(v1: T1): NodeFuture[R] }
  trait NodeFunction2[-T1, -T2, +R] { def apply(v1: T1, v2: T2): R; def apply$queued(v1: T1, v2: T2): NodeFuture[R] }

  object asNode {
    def apply[R](f: () => R): NodeFunction0[R] = ???
    def apply[T1, R](f: T1 => R): NodeFunction1[T1, R] = ???
    def apply[T1, T2, R](f: (T1, T2) => R): NodeFunction2[T1, T2, R] = ???
  }

  object asyncLazyWithAnyRuntimeEnv {
    final class Lazy[R] { def deref: R = ???; def deref$queued: NodeFuture[R] = ??? }
    def apply[R](f: => R): Lazy[R] = ???
  }
}

package optimus {
  import optimus.graph._
  import optimus.platform.storable.Entity

  package object platform {
    def storeContext: java.time.Instant = ???
    type reified = optimus.platform.annotations.internal._reified
    def given[T](tweaks: Tweak*)(f: => T): T = f
    def nodeFutureOf[T](v: T): NodeFuture[T] = ???
    implicit def value2TweakTarget[A](value: A): TweakTargetKey[A, Entity => A] = ???
  }
}

package optimus.graph {
  trait CompletableNode[+T]
  import optimus.entity.IndexInfo
  import optimus.platform.{BusinessEvent, PropertyTweak, Tweak}
  import optimus.platform.storable.{Entity, Key, Storable}

  trait NodeFuture[+T]
  class NodeTaskInfo
  class AsyncNodeTaskInfo extends NodeTaskInfo

  class PropertyInfo[R] extends NodeTaskInfo {
    type PropType = R
    def name: String = ???
    def pickler: optimus.platform.pickling.Pickler[R] = ???
  }
  abstract class DefPropertyInfo[E, WhenL, SetL, R] extends PropertyInfo[R]
  abstract class DefPropertyInfo0[E, WhenL, SetL, R] extends DefPropertyInfo[E, WhenL, SetL, R]
  class ReallyNontweakablePropertyInfo[E <: Storable, R] extends DefPropertyInfo0[E, E => Boolean, E => R, R] {
    def getValue(e: E): R = ???
  }

  trait TweakTarget[R, SetT] {
    def :=(value: => R): Tweak = ???
  }
  trait TweakTargetKey[R, SetT] extends TweakTarget[R, SetT]
  trait PropertyTarget[E, WhenT <: AnyRef, SetT <: AnyRef, R] extends TweakTarget[R, SetT] {
    this: DefPropertyInfo[E, WhenT, SetT, R] =>
    override def :=(value: => R): PropertyTweak[E, WhenT] = ???
  }

  class BaseIndexPropertyInfo[E <: Storable, R] extends ReallyNontweakablePropertyInfo[E, R] {
    def makeKey(key: PropType): Key[E] = ???
    final def indexInfo: IndexInfo[E, R] = ???
  }
  final class IndexPropertyInfo[E <: Entity, R] extends BaseIndexPropertyInfo[E, R] {
    def find(key: Any): Iterable[E] = ???
  }
  final class UniqueIndexPropertyInfo[E <: Entity, R] extends BaseIndexPropertyInfo[E, R] {
    def get(k: R): E = ???
    def getOption(k: R): Option[E] = ???
  }
  final class EventIndexPropertyInfo[E <: BusinessEvent, R] extends BaseIndexPropertyInfo[E, R] {
    def find(key: Any): Iterable[E] = ???
  }
  final class EventUniqueIndexPropertyInfo[E <: BusinessEvent, R] extends BaseIndexPropertyInfo[E, R] {
    def get(key: PropType): E = ???
    def getOption(key: PropType): Option[E] = ???
  }
}

// The real platform ships these for its own IDE extension, which adds them as parents so that concrete
// entities and events are not reported as leaving the members abstract that later compiler phases implement.
package intellij.only {
  import optimus.entity.EntityInfo
  import optimus.platform.storable._

  trait DoNotUseIJCompileTimeEntityInjectedImplementation extends Entity {
    override def $info: EntityInfo = ???
    override def dal$entityRef: EntityReference = ???
    override def dal$isTemporary: Boolean = ???
  }

  trait DoNotUseIJCompileTimeEventInjectedImplementation extends Storable {
    type InfoType = EventInfo
    override def $info: EventInfo = ???
    def cmid: Option[String] = ???
  }
}

// What the real entity plugin looks up by name before or during typer, beyond what its own jar provides.
package optimus.platform.annotations {
  import scala.annotation.StaticAnnotation
  class autoGenCreation extends StaticAnnotation
  class nodeSync extends StaticAnnotation
  class alwaysAutoAsyncArgs extends StaticAnnotation
  class assumeParallelizableInClosure extends StaticAnnotation
  class backingStore extends StaticAnnotation
  class byInstanceOnly extends StaticAnnotation
  class c2p extends StaticAnnotation
  class captureByValue extends StaticAnnotation
  class closuresEnterGraph extends StaticAnnotation
  class defAsyncCreator extends StaticAnnotation
  class defJobCreator extends StaticAnnotation
  class defNodeCreator extends StaticAnnotation
  class elevated extends StaticAnnotation
  class expectingTweaks extends StaticAnnotation
  class exported extends StaticAnnotation
  class handle extends StaticAnnotation
  class miscFlags(flags: Int) extends StaticAnnotation
  class nodeLift extends StaticAnnotation
  class nodeLiftByName extends StaticAnnotation
  class nodeLiftByValue extends StaticAnnotation
  class nodeLiftQueued extends StaticAnnotation
  class nonTweakable extends StaticAnnotation
  class onlyTweakableArg extends StaticAnnotation
  class poisoned extends StaticAnnotation
  class propertyNodeLift extends StaticAnnotation
  class scenarioIndependentInternal extends StaticAnnotation
  class scenarioIndependentTransparent extends StaticAnnotation
  class suppressAutoAsync extends StaticAnnotation
  class tweakOperator extends StaticAnnotation
  class tweakable extends StaticAnnotation
  class valNodeCreator extends StaticAnnotation
  class withLocationTag extends StaticAnnotation
  class withNodeClassID extends StaticAnnotation
  package internal {
    class AccelerateInfoAnnotation extends StaticAnnotation
    class Generated extends StaticAnnotation
    class _fullTextSearch extends StaticAnnotation
    class _projected extends StaticAnnotation
    class _reified extends StaticAnnotation
  }
}

package optimus.platform.pickling {
  trait Pickler[T]
  object PicklingMacros { def findPickler[T](t: T): Pickler[T] = ??? }
}

package optimus.platform.internal {
  import optimus.platform.storable.Storable
  object PluginMacros {
    def getIsCollection[E <: Storable](expr: E => Any): Boolean = false
    def findInheritPropertyInfoForCompoundKey[E <: Storable](expr: E => Any): optimus.graph.PropertyInfo[_] = ???
  }
}

package optimus.graph {
  import optimus.entity.IndexInfo
  import optimus.platform.BusinessEvent
  import optimus.platform.pickling.Pickler
  import optimus.platform.storable._

  object CorePluginSupport

  // The key and index descriptors that the generated companion members are typed with.
  object PluginSupport {
    def genReifiedLambda[T](f: T): optimus.platform.relational.tree.LambdaElement = ???
    abstract class InferredMetaKeyBase[E <: Storable, K] extends IndexInfo[E, K] {
      class UniqueKeyImpl(protected val p: K) extends Key[E]
      class NonUniqueKeyImpl(protected val p: K) extends Key[E]
    }
    class InferredMetaKey[E <: Storable, K <: Product] extends InferredMetaKeyBase[E, K]
    class InferredMetaKey1[E <: Storable, P1] extends InferredMetaKeyBase[E, P1]
    class InferredIndexInfo[E <: Storable, K <: Product] extends InferredMetaKey[E, K]
    class InferredIndexInfo1[E <: Storable, A] extends InferredMetaKey1[E, A]

    trait EntityGetOps[A <: Entity, K] {
      def get(k: K): A = ???
      def getOption(k: K): Option[A] = ???
    }
    trait IndexFindOps[A <: Entity, K] { def find(key: Any): Iterable[A] = ??? }
    trait IndexFindEventOps[A <: BusinessEvent, K] { def find(k: K): Iterable[A] = ??? }

    // @key / @indexed val
    def genQueryableEntityKeyInfo[E <: Entity, P1](name: String, prop: BaseIndexPropertyInfo[E, P1], indexed: Boolean, default: Boolean, isCollection: Boolean, storableClass: Class[_]): InferredMetaKey1[E, P1] with EntityGetOps[E, P1] = ???
    def genEventKeyInfo[E <: BusinessEvent, P1](name: String, prop: BaseIndexPropertyInfo[E, P1], indexed: Boolean, default: Boolean, isCollection: Boolean, storableClass: Class[_]): InferredMetaKey1[E, P1] = ???
    def genQueryableIndexInfo[E <: Entity, P1](name: String, prop: BaseIndexPropertyInfo[E, P1], isCollection: Boolean, storableClass: Class[_]): InferredIndexInfo1[E, P1] with IndexFindOps[E, P1] = ???
    def genQueryableEventIndexInfo[E <: BusinessEvent, P1](name: String, prop: BaseIndexPropertyInfo[E, P1], isCollection: Boolean, storableClass: Class[_]): InferredIndexInfo1[E, P1] with IndexFindEventOps[E, P1] = ???
    // @key / @indexed def over one property
    def genQueryableEntityKeyInfo[E <: Entity, P1](name: String, ns: String, f: E => P1, pickler: => Pickler[P1], indexed: Boolean, default: Boolean, isCollection: Boolean, storableClass: Class[_]): InferredMetaKey1[E, P1] with EntityGetOps[E, P1] = ???
    def genEventKeyInfo[E <: BusinessEvent, P1](name: String, ns: String, f: E => P1, pickler: => Pickler[P1], indexed: Boolean, default: Boolean, isCollection: Boolean, storableClass: Class[_]): InferredMetaKey1[E, P1] = ???
    def genQueryableIndexInfo[E <: Entity, P1](name: String, ns: String, f: E => P1, pickler: => Pickler[P1], isCollection: Boolean, storableClass: Class[_]): InferredIndexInfo1[E, P1] with IndexFindOps[E, P1] = ???
    def genQueryableEventIndexInfo[E <: BusinessEvent, P1](name: String, ns: String, f: E => P1, pickler: => Pickler[P1], isCollection: Boolean, storableClass: Class[_]): InferredIndexInfo1[E, P1] with IndexFindEventOps[E, P1] = ???
    // @key / @indexed def over several properties
    def genQueryableEntityKeyInfo[E <: Entity, K <: Product](name: String, ns: Seq[String], f: E => K, picklers: => Seq[Pickler[_]], indexed: Boolean, default: Boolean, isCollection: Boolean, storableClass: Class[_]): InferredMetaKey[E, K] with EntityGetOps[E, K] = ???
    def genEventKeyInfo[E <: BusinessEvent, K <: Product](name: String, ns: Seq[String], f: E => K, picklers: => Seq[Pickler[_]], indexed: Boolean, default: Boolean, isCollection: Boolean, storableClass: Class[_]): InferredMetaKey[E, K] = ???
    def genQueryableIndexInfo[E <: Entity, K <: Product](name: String, ns: Seq[String], f: E => K, picklers: => Seq[Pickler[_]], isCollection: Boolean, storableClass: Class[_]): InferredIndexInfo[E, K] with IndexFindOps[E, K] = ???

    def getEntityByKeyAtNow[E <: Entity](key: Key[E]): E = ???
    def getEntityByKeyAtNowOption[E <: Entity](key: Key[E]): Option[E] = ???
    def getEventByKeyAtNow[E <: BusinessEvent](key: Key[E]): E = ???
    def getEventByKeyAtNowOption[E <: BusinessEvent](key: Key[E]): Option[E] = ???
  }
}

package optimus.platform.relational.tree {
  class LambdaElement
}
