import org.jetbrains.sbtidea.Keys._

val scala213 = "2.13.18"

ThisBuild / scalaVersion       := scala213
ThisBuild / intellijPluginName := "data-class-injector-demo"
ThisBuild / intellijBuild      := "253.33514.17"
ThisBuild / intellijPlatform   := IntelliJPlatform.IdeaCommunity

// What the code under test sees: scala-library and data-class as module libraries,
// and scalac itself for the check that the samples mean what the tests say they mean.
lazy val fixtures = project
  .in(file("fixtures"))
  .settings(
    libraryDependencies ++= Seq(
      "io.github.alexarchambault" %% "data-class" % "0.2.6",
      "org.scala-lang" % "scala-compiler" % scala213,
    ),
  )

lazy val root = project
  .in(file("."))
  .enablePlugins(SbtIdeaPlugin)
  .settings(
    name    := "data-class-injector-demo",
    version := "0.1.0",
    scalacOptions ++= Seq("-deprecation", "-feature", "-release", "17"),
    intellijPlugins ++= Seq(
      "com.intellij.java".toPlugin,
      "org.intellij.scala:2025.3.41".toPlugin,
    ),
    libraryDependencies ++= Seq(
      "junit" % "junit" % "4.13.2" % Test,
      "com.github.sbt" % "junit-interface" % "0.13.3" % Test,
      "org.opentest4j" % "opentest4j" % "1.3.0" % Test,
    ),
    // The test JVM loads this plugin from target/plugin (-Dplugin.path), not from target/classes. sbt-idea-plugin
    // repackages before `test` only, so without this `testOnly` runs the previously packaged injector.
    Test / definedTests := (Test / definedTests).dependsOn(packageArtifact).value,
    // Incremental packaging (sbt-idea-plugin 5.1.0-RC5) left a recompiled class out of the jar, so package from scratch.
    packageArtifact := packageArtifact.dependsOn(Def.task(IO.delete(packageOutputDir.value))).value,
    testOptions += Tests.Argument(TestFrameworks.JUnit, "-v", "-a"),
    // Lets the fixture read the JDK and the jars sbt resolved, which are outside the test project.
    Test / javaOptions += "-DNO_FS_ROOTS_ACCESS_CHECK=true",
    Test / javaOptions ++= {
      val all      = (fixtures / Compile / dependencyClasspath).value.map(_.data)
      val compiler = (fixtures / scalaInstance).value.allJars.toSeq
      def path(fs: Seq[File]) = fs.map(_.getAbsolutePath).mkString(java.io.File.pathSeparator)
      Seq(
        s"-Ddemo.library.classpath=${path(all.filterNot(f => f.getName.startsWith("scala-compiler") || f.getName.startsWith("scala-reflect")))}",
        s"-Ddemo.scalac.classpath=${path((compiler ++ all).distinct)}",
      )
    },
  )
