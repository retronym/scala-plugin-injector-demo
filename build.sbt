import org.jetbrains.sbtidea.Keys._

val scala213 = "2.13.18"

ThisBuild / scalaVersion       := scala213
ThisBuild / intellijPluginName := "data-class-injector-demo"
ThisBuild / intellijBuild      := "253.33514.17"
ThisBuild / intellijPlatform   := IntelliJPlatform.IdeaCommunity

// The Scala plugin to build and test against: a packaged plugin directory (one that has `lib/scalaCommunity.jar`),
// here a snapshot with the extended SyntheticMembersInjector, or None for the released plugin from the Marketplace.
// SCALA_PLUGIN_DIR overrides it; set it to the empty string for the released plugin.
val scalaPluginDir: Option[File] =
  sys.env.get("SCALA_PLUGIN_DIR").orElse(Some(sys.props("user.home") + "/.ScalaPluginIU/injector-hook-builds/4406ba586d/Scala"))
    .filter(_.nonEmpty).map(file)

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

// ---------------------------------------------------------------------------------------------------------
// Optimus. The entity plugin is not published, so it is compiled from a local checkout of optimus-cirrus when
// there is one; without it the Optimus cases are checked against the IDE only.

val optimusCirrus = settingKey[File]("checkout of https://github.com/morganstanley/optimus-cirrus")
ThisBuild / optimusCirrus := file(sys.env.getOrElse("OPTIMUS_CIRRUS_HOME", sys.props("user.home") + "/code/morganstanley/optimus-cirrus"))

def optimusProjects = Def.setting(optimusCirrus.value / "optimus" / "platform" / "projects")
def optimusSources(projects: String*) = Def.setting {
  projects.flatMap(p => Seq("scala", "scala-2.13", "loom-off").map(d => optimusProjects.value / p / "src" / "main" / d))
}
val compilerPluginSettings = Seq(
  libraryDependencies ++= Seq("org.scala-lang" % "scala-compiler" % scala213, "com.typesafe" % "config" % "1.4.3"),
  scalacOptions ++= Seq("-nowarn", "-language:postfixOps"),
)

// Optimus's plugin for conditional compilation, which the entity plugin's own sources need.
lazy val optimusStagingPlugin = project
  .in(file("optimus/staging-plugin"))
  .settings(
    compilerPluginSettings,
    Compile / unmanagedSourceDirectories := optimusSources("alarms", "spray_json", "stagingplugin", "scala_compat").value,
    Compile / unmanagedResourceDirectories := Seq(optimusProjects.value / "stagingplugin" / "src" / "main" / "resources"),
    libraryDependencies ++= Seq(
      "org.scala-lang.modules" %% "scala-collection-compat" % "2.12.0",
      "org.scala-lang.modules" %% "scala-parallel-collections" % "1.0.4",
    ),
    // These two use profiler hooks of Morgan Stanley's scalac. PluginData is regenerated without the three lines that do.
    Compile / unmanagedSources / excludeFilter := HiddenFileFilter || "Profiler.scala" || "PluginData.scala",
    Compile / sourceGenerators += Def.task {
      val source = optimusProjects.value / "alarms/src/main/scala/optimus/tools/scalacplugins/entity/PluginData.scala"
      if (!source.exists) Nil
      else {
        val original = IO.read(source)
        val start    = original.indexOf("val thresholdProfiler =")
        val end      = original.indexOf("\n", original.indexOf("global.currentRun.profiler = "))
        require(start > 0 && end > start, s"$source no longer has the profiler lines")
        val out = (Compile / sourceManaged).value / "PluginData.scala"
        IO.write(out, original.substring(0, start) + original.substring(end))
        Seq(out)
      }
    }.taskValue,
  )

lazy val optimusEntityPlugin = project
  .in(file("optimus/entity-plugin"))
  .dependsOn(optimusStagingPlugin)
  .settings(
    compilerPluginSettings,
    Compile / unmanagedSourceDirectories := optimusSources("entityplugin").value,
    Compile / unmanagedResourceDirectories := Seq(optimusProjects.value / "entityplugin" / "src" / "main" / "resources"),
    scalacOptions ++= {
      val staging = (optimusStagingPlugin / Compile / packageBin).value +: (optimusStagingPlugin / Compile / dependencyClasspath).value.map(_.data)
      Seq(s"-Xplugin:${staging.mkString(java.io.File.pathSeparator)}", "-Xplugin-require:staging")
    },
  )

// Hand-written stand-ins for the part of the Optimus platform that user code and the plugin's output refer to.
lazy val optimusStubs = project
  .in(file("optimus/stubs"))
  .settings(scalacOptions ++= Seq("-nowarn"))

lazy val root = project
  .in(file("."))
  .enablePlugins(SbtIdeaPlugin)
  .settings(
    name    := "data-class-injector-demo",
    version := "0.1.0",
    scalacOptions ++= Seq("-deprecation", "-feature", "-release", "17"),
    intellijPlugins += "com.intellij.java".toPlugin,
    intellijPlugins ++= (if (scalaPluginDir.isEmpty) Seq("org.intellij.scala:2025.3.41".toPlugin) else Nil),
    // A local plugin directory takes the place of the downloaded one: its jars on the classpath, and its parent
    // directory as the place where the test IDE looks for plugins.
    Compile / unmanagedJars ++= scalaPluginDir.toSeq.flatMap { dir =>
      require((dir / "lib" / "scalaCommunity.jar").isFile, s"not a packaged Scala plugin: $dir")
      ((dir / "lib") * "*.jar").get ++ ((dir / "lib" / "modules") * "*.jar").get
    },
    Test / javaOptions ++= scalaPluginDir.toSeq.map(dir => s"-Didea.plugins.path=${dir.getParentFile}"),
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
      val libraries = (fixtures / Compile / dependencyClasspath).value.map(_.data)
      val driver    = (fixtures / Compile / fullClasspath).value.map(_.data)
      def isCompiler(f: File) = f.getName.startsWith("scala-compiler") || f.getName.startsWith("scala-reflect")
      def path(fs: Seq[File]) = fs.map(_.getAbsolutePath).mkString(java.io.File.pathSeparator)
      Seq(
        s"-Ddemo.cases=${baseDirectory.value / "src" / "test" / "cases"}",
        // What the code in a test case sees, in the IDE and in scalac.
        s"-Ddemo.library.classpath=${path(libraries.filterNot(isCompiler))}",
        // scalac itself and testkit.ScalacDriver.
        s"-Ddemo.scalac.classpath=${path(driver)}",
      )
    },
    Test / javaOptions ++= Def.taskDyn {
      def path(fs: Seq[File]) = fs.map(_.getAbsolutePath).mkString(java.io.File.pathSeparator)
      val stubs = Def.task {
        val scalaLibrary = (optimusStubs / Compile / dependencyClasspath).value.map(_.data)
        // The test IDE keeps indexes between runs and does not notice a jar that changed in place, so the jar it is
        // given is named after its content.
        val built  = (optimusStubs / Compile / packageBin).value
        val hashed = target.value / "optimus-stubs" / s"optimus-stubs-${sbt.io.Hash.toHex(sbt.io.Hash(built)).take(12)}.jar"
        if (!hashed.exists) { IO.delete(hashed.getParentFile); IO.copyFile(built, hashed) }
        s"-Ddemo.optimus.library.classpath=${path(scalaLibrary :+ hashed)}"
      }
      if ((optimusCirrus.value / "optimus").isDirectory) Def.task {
        def isCompiler(f: File) = Seq("scala-compiler", "scala-reflect", "scala-library").exists(f.getName.startsWith)
        val staging = ((optimusStagingPlugin / Compile / packageBin).value +: (optimusStagingPlugin / Compile / externalDependencyClasspath).value.map(_.data)).filterNot(isCompiler)
        val entity  = (optimusEntityPlugin / Compile / packageBin).value +: staging
        Seq(stubs.value, s"-Ddemo.optimus.staging.classpath=${path(staging)}", s"-Ddemo.optimus.plugin.classpath=${path(entity)}")
      }
      else Def.task(Seq(stubs.value, "-Ddemo.optimus.staging.classpath=", "-Ddemo.optimus.plugin.classpath="))
    }.value,
  )
