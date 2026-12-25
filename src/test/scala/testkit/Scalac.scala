package testkit

import java.io.File
import java.net.URLClassLoader
import java.nio.file.Path

/** Real scalac, loaded apart from the IDE's own Scala classes. */
final class Scalac(compilerClasspath: Seq[Path], classpath: Seq[Path], options: Seq[String]) {

  private lazy val compileMethod = {
    val loader = new URLClassLoader(compilerClasspath.map(_.toUri.toURL).toArray, ClassLoader.getPlatformClassLoader)
    loader.loadClass("testkit.ScalacDriver")
      .getMethod("compile", classOf[String], classOf[String], classOf[Array[String]], classOf[String])
  }

  /** Errors as (line, message); line 0 when scalac gave no position in the file. */
  def errors(fileName: String, source: String): Seq[(Int, String)] = {
    val result = compileMethod.invoke(null, fileName, source, options.toArray, classpath.mkString(File.pathSeparator))
    result.asInstanceOf[Array[String]].toSeq.map { error =>
      val Array(line, message) = error.split("\t", 2)
      line.toInt -> message
    }
  }
}
