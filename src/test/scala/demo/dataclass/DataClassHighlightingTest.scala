package demo.dataclass

import org.junit.Assert._

/**
 * Highlights each sample and compares the errors with `Sample.ide`.
 *
 * For most samples that is "none where scalac accepts, some where scalac rejects". The samples with
 * `Sample.limitation` set are the ones where the IDE gets it wrong: the test passes by asserting the
 * wrong result, so that it fails, and gets attention, if the behaviour ever changes.
 */
class DataClassHighlightingTest extends DataClassTestBase {

  private def check(sample: Sample): Unit = {
    configure(sample)
    assertEquals(sample.ide.mkString("\n"), errors().mkString("\n"))
  }

  def testOutside(): Unit             = check(Samples.outside)
  def testInsideBody(): Unit          = check(Samples.insideBody)
  def testNestedClass(): Unit         = check(Samples.nestedClass)
  def testImplementsInherited(): Unit = check(Samples.implementsInherited)
  def testGeneric(): Unit             = check(Samples.generic)
  def testSince(): Unit               = check(Samples.since)
  def testExistingCompanion(): Unit   = check(Samples.existingCompanion)
  def testNestedInObject(): Unit      = check(Samples.nestedInObject)
  def testOptionSetters(): Unit       = check(Samples.optionSetters)
  def testNoApply(): Unit             = check(Samples.noApply)
  def testTwoParameterLists(): Unit   = check(Samples.twoParameterLists)
  def testExplicitModifiers(): Unit   = check(Samples.explicitModifiers)

  def testNoCopy(): Unit              = check(Samples.noCopy)
  def testNoUnapply(): Unit           = check(Samples.noUnapply)
  def testIsFinal(): Unit             = check(Samples.isFinal)
  def testFieldIsVal(): Unit          = check(Samples.fieldIsVal)
  def testFieldType(): Unit           = check(Samples.fieldType)
  def testPrivateField(): Unit        = check(Samples.privateField)
  def testApplyHasNoDefaults(): Unit  = check(Samples.applyHasNoDefaults)
  def testSinceArities(): Unit        = check(Samples.sinceArities)
  def testNoApplyRejected(): Unit     = check(Samples.noApplyRejected)
  def testUnrelatedAnnotation(): Unit = check(Samples.unrelatedAnnotation)

  def testEverySampleIsChecked(): Unit = {
    val tested = getClass.getMethods.map(_.getName).filter(_.startsWith("test")).map(_.stripPrefix("test").toLowerCase).toSet
    assertEquals(Set.empty[String], Samples.all.map(_.name.toLowerCase).toSet -- tested)
  }
}
