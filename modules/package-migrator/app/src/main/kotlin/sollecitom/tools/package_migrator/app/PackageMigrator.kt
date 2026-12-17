package sollecitom.tools.package_migrator.app

import sollecitom.tools.package_migrator.domain.Project
import sollecitom.tools.package_migrator.domain.jvm
import sollecitom.tools.package_migrator.domain.packageMigrations
import java.nio.file.Paths

fun main(args: Array<String>) {
    val usage = "Usage: package-migrator --project <directory> --from <package> --to <package>"
    require(args.size == 6) { usage }
    val options = args.toList().chunked(2).associate { it.first() to it.last() }
    require(options.keys == setOf("--project", "--from", "--to") && options.values.none { it.isBlank() }) { usage }
    val root = Paths.get(options.getValue("--project")).toRealPath()
    val project = Project.jvm(projectRootDirectory = root)
    packageMigrations(options.getValue("--from") to options.getValue("--to")).single().applyTo(project)
}
