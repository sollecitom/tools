package sollecitom.tools.package_migrator.domain

import sollecitom.libs.swissknife.logger.core.loggable.Loggable
import java.io.File
import java.nio.file.Path
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.StandardCopyOption
import kotlin.io.path.createDirectories
import kotlin.io.path.deleteExisting
import kotlin.io.path.isDirectory
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.moveTo
import kotlin.io.path.pathString
import kotlin.io.path.readText
import kotlin.io.path.writeText

internal data class StaticPackageMigration(private val fromPackage: Package, private val toPackage: Package) : ProjectMigration {

    override fun applyTo(project: Project) {

        val root = project.rootDirectory.path
        val references = fromPackage.referencesRegex()
        val changes = project.rootDirectory.files.filterNot { it.isWithinFolder(project.excludedFolderNames, root) || Files.isSymbolicLink(it) }
            .mapNotNull { source ->
                val segments = source.segmentsWithin(root)
                val start = segments.indexOfPackage(fromPackage)
                val target = if (start == null) source else
                    (segments.take(start) + toPackage.segments + segments.drop(start + fromPackage.segments.size)).fold(root, Path::resolve)
                val replacement = if (source.fileName.toString().substringAfterLast('.') in textExtensions) {
                    val original = source.readText()
                    original.replace(references) {
                        if (it.groups[PATH_REFERENCE] != null) toPackage.asPath.pathString else toPackage.name
                    }.takeUnless { it == original }
                } else null
                if (target == source && replacement == null) null else Change(source, target, replacement)
            }.toList()
        val sources = changes.map { it.source }.toSet()
        require(changes.map { it.target }.distinct().size == changes.size) { "Multiple sources have the same destination" }
        for ((_, target) in changes) {
            require(target in sources || !Files.exists(target, LinkOption.NOFOLLOW_LINKS)) { "Destination exists: $target" }
            generateSequence(target.parent) { it.parent }.takeWhile { it != root }.forEach {
                require(!Files.exists(it, LinkOption.NOFOLLOW_LINKS) || Files.isDirectory(it, LinkOption.NOFOLLOW_LINKS)) { "Unsafe destination: $it" }
            }
        }
        if (changes.isEmpty()) return
        val backup = Files.createTempDirectory(root, ".package-migration-")
        val staged = mutableListOf<Pair<Path, Path>>()
        val written = mutableListOf<Path>()
        try {
            for ((source) in changes) {
                val saved = backup.resolve(root.relativize(source))
                saved.parent.createDirectories()
                source.moveTo(saved)
                staged.add(source to saved)
            }
            for ((source, target, replacement) in changes) {
                target.parent.createDirectories()
                Files.copy(backup.resolve(root.relativize(source)), target, StandardCopyOption.COPY_ATTRIBUTES)
                written.add(target)
                if (replacement != null) target.writeText(replacement)
            }
        } catch (failure: Exception) {
            logger.info { "Restoring originals from $backup" }
            written.asReversed().forEach { Files.deleteIfExists(it) }
            staged.asReversed().forEach { (source, saved) -> saved.moveTo(source) }
            backup.toFile().deleteRecursively()
            throw failure
        }
        backup.toFile().deleteRecursively()
        changes.filter { it.source != it.target }.map { it.source }.forEach {
            if (it.parent.isDirectory()) it.deleteEmptyParents(upTo = it.sourceSetRoot(fromPackage, root))
        }
    }

    private data class Change(val source: Path, val target: Path, val replacement: String?)

    private fun Path.deleteEmptyParents(upTo: Path) = generateSequence(parent, Path::getParent)
        .takeWhile { it != upTo && it.startsWith(upTo) }
        .takeWhile { it.listDirectoryEntries().isEmpty() }
        .forEach {
            it.deleteExisting()
            logger.info { "Deleted directory $it" }
        }

    private fun Path.sourceSetRoot(containingPackage: Package, root: Path): Path = segmentsWithin(root)
        .let { segments -> segments.take(checkNotNull(segments.indexOfPackage(containingPackage))) }
        .fold(root, Path::resolve)

    private fun Path.isWithinFolder(folderNames: Set<String>, root: Path) = segmentsWithin(root).takeWhile { it != SOURCE_DIRECTORY_NAME }.any { it in folderNames }

    private fun Path.isWithinPackage(prospectiveContainingPackage: Package, root: Path) = segmentsWithin(root).indexOfPackage(prospectiveContainingPackage) != null

    private fun Path.segmentsWithin(root: Path): List<String> = root.relativize(this).map(Path::pathString)

    private fun List<String>.indexOfPackage(containingPackage: Package): Int? = indexOf(SOURCE_DIRECTORY_NAME)
        .takeIf { it >= 0 }
        ?.let { it + SOURCE_SET_ROOT_DEPTH }
        ?.takeIf { packageStart -> drop(packageStart).take(containingPackage.segments.size) == containingPackage.segments }

    private fun Package.referencesRegex() = Regex("(?<$PATH_REFERENCE>${pathReferencePattern()})|${nameReferencePattern()}")

    private fun Package.pathReferencePattern(): String {

        val path = Regex.escape(asPath.pathString)
        return if (segments.size > 1) "$PATH_START$path$IDENTIFIER_END" else "$PATH_START$path(?=$SEPARATOR)"
    }

    private fun Package.nameReferencePattern(): String {

        val name = Regex.escape(name)
        return if (segments.size > 1) "$NAME_START$name$IDENTIFIER_END" else "$DECLARATION_START$name$IDENTIFIER_END|$NAME_START$name$QUALIFIED_TYPE_FOLLOWS"
    }

    companion object : Loggable() {

        private val textExtensions = setOf("kt", "kts", "java", "groovy", "scala", "xml", "json", "properties", "yaml", "yml", "md", "txt", "toml", "gradle", "conf")
        private const val PATH_REFERENCE = "path"
        private const val SOURCE_DIRECTORY_NAME = "src"
        private const val SOURCE_SET_ROOT_DEPTH = 3
        private val SEPARATOR = "\\${File.separatorChar}"
        private val SOURCE_SET_ROOT = "$SOURCE_DIRECTORY_NAME$SEPARATOR[^$SEPARATOR]{1,64}$SEPARATOR[^$SEPARATOR]{1,64}$SEPARATOR"
        private val PATH_START = "(?:(?<![\\w$.$SEPARATOR])|(?<=$SOURCE_SET_ROOT))"
        private const val NAME_START = "(?<![\\w$.])"
        private const val DECLARATION_START = "(?<=\\b(?:package|import)\\s{1,16})"
        private const val IDENTIFIER_END = "(?![\\w$])"
        private const val QUALIFIED_TYPE_FOLLOWS = "(?=(?:\\.[a-z_$][\\w$]*)*\\.[A-Z])"
    }
}

fun ProjectMigration.Companion.changePackageName(from: String, to: String): ProjectMigration = StaticPackageMigration(fromPackage = from.let(::Package), toPackage = to.let(::Package))
