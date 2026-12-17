package sollecitom.tools.package_migrator.domain

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.api.TestInstance.Lifecycle.PER_CLASS
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.exists
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.readText
import kotlin.io.path.writeText

@TestInstance(PER_CLASS)
class StaticPackageMigrationTests {

    @Test
    fun `a collision leaves references and paths untouched`(@TempDir root: Path) {
        root.file("src/main/kotlin/a/Foo.kt", "package a")
        root.file("src/main/kotlin/b/Foo.kt", "package b")
        root.file("src/main/kotlin/Other.kt", "import a.Foo")
        org.junit.jupiter.api.assertThrows<IllegalArgumentException> {
            ProjectMigration.changePackageName("a", "b").applyTo(Project.jvm(root))
        }
        assertThat(root.resolve("src/main/kotlin/Other.kt").readText()).isEqualTo("import a.Foo")
        assertThat(root.resolve("src/main/kotlin/a/Foo.kt").readText()).isEqualTo("package a")
    }

    @Test
    fun `only whole package segments are migrated, in contents and paths`(@TempDir temporaryDirectory: Path) {

        val root = temporaryDirectory.resolve("a/b/c-service").createDirectories()
        root.file("src/main/kotlin/a/b/c/Foo.kt", "package a.b.c\nimport a.b.common.Bar\nimport xa.b.c.Baz\nval path = \"src/main/kotlin/a/b/c\"\n")
        root.file("src/main/kotlin/a/b/c/d/Qux.kt", "package a.b.c.d\n")
        root.file("src/main/kotlin/a/b/common/Bar.kt", "package a.b.common\n")
        val project = Project.jvm(root)

        ProjectMigration.changePackageName(from = "a.b.c", to = "b.d").applyTo(project)

        assertThat(root.resolve("src/main/kotlin/b/d/Foo.kt").readText()).isEqualTo("package b.d\nimport a.b.common.Bar\nimport xa.b.c.Baz\nval path = \"src/main/kotlin/b/d\"\n")
        assertThat(root.resolve("src/main/kotlin/b/d/d/Qux.kt").readText()).isEqualTo("package b.d.d\n")
        assertThat(root.resolve("src/main/kotlin/a/b/common/Bar.kt").readText()).isEqualTo("package a.b.common\n")
        assertThat(root.resolve("src/main/kotlin/a/b/c").exists()).isFalse()
    }

    @Test
    fun `a package can be migrated into one of its own subpackages`(@TempDir root: Path) {

        root.file("src/main/kotlin/a/b/Foo.kt", "package a.b\nimport a.b.c.Qux\n")
        root.file("src/main/kotlin/a/b/c/Qux.kt", "package a.b.c\n")
        val project = Project.jvm(root)

        ProjectMigration.changePackageName(from = "a.b", to = "a.b.v2").applyTo(project)

        assertThat(root.resolve("src/main/kotlin/a/b/v2/Foo.kt").readText()).isEqualTo("package a.b.v2\nimport a.b.v2.c.Qux\n")
        assertThat(root.resolve("src/main/kotlin/a/b/v2/c/Qux.kt").readText()).isEqualTo("package a.b.v2.c\n")
        assertThat(root.resolve("src/main/kotlin/a/b").listDirectoryEntries().map { it.name }).containsExactly("v2")
        assertThat(root.resolve("src/main/kotlin").listDirectoryEntries().map { it.name }).containsExactly("a")
    }

    @Test
    fun `source directories emptied by the migration are deleted up to the source set root`(@TempDir root: Path) {

        root.file("src/main/kotlin/a/b/Foo.kt", "package a.b\n")
        val project = Project.jvm(root)

        ProjectMigration.changePackageName(from = "a.b", to = "c.d").applyTo(project)

        assertThat(root.resolve("src/main/kotlin").listDirectoryEntries().map { it.name }).containsExactly("c")
        assertThat(root.resolve("src/main/kotlin/c/d/Foo.kt").readText()).isEqualTo("package c.d\n")
    }

    @Test
    fun `a single segment package is rewritten as a package name or as a path depending on its context`(@TempDir root: Path) {

        root.file("src/main/kotlin/a/Foo.kt", "package a\nimport a.Bar\nval bar = a.Bar()\nval path = \"src/main/kotlin/a/Foo.kt\"\n")
        root.file("src/main/kotlin/a/Bar.kt", "package a\n")
        val project = Project.jvm(root)

        ProjectMigration.changePackageName(from = "a", to = "b.c").applyTo(project)

        assertThat(root.resolve("src/main/kotlin/b/c/Foo.kt").readText()).isEqualTo("package b.c\nimport b.c.Bar\nval bar = b.c.Bar()\nval path = \"src/main/kotlin/b/c/Foo.kt\"\n")
        assertThat(root.resolve("src/main/kotlin/b/c/Bar.kt").readText()).isEqualTo("package b.c\n")
    }

    @Test
    fun `excluded directories are never moved or rewritten`(@TempDir root: Path) {

        root.file("src/main/kotlin/a/b/c/Foo.kt", "package a.b.c\n")
        root.file("build/generated/a/b/c/Gen.kt", "package a.b.c\n")
        root.file(".idea/a/b/c/Workspace.kt", "package a.b.c\n")
        val project = Project.jvm(root)

        ProjectMigration.changePackageName(from = "a.b.c", to = "b.d").applyTo(project)

        assertThat(root.resolve("src/main/kotlin/b/d/Foo.kt").exists()).isTrue()
        assertThat(root.resolve("build/generated/a/b/c/Gen.kt").readText()).isEqualTo("package a.b.c\n")
        assertThat(root.resolve(".idea/a/b/c/Workspace.kt").readText()).isEqualTo("package a.b.c\n")
    }

    @Test
    fun `packages that merely end with the migrated package's segments are left alone`(@TempDir root: Path) {

        root.file("src/main/kotlin/a/b/c/Foo.kt", "package a.b.c\nimport x.a.b.c.Other\n")
        root.file("src/main/kotlin/x/a/b/c/Other.kt", "package x.a.b.c\nval path = \"src/main/kotlin/x/a/b/c\"\n")
        val project = Project.jvm(root)

        ProjectMigration.changePackageName(from = "a.b.c", to = "b.d").applyTo(project)

        assertThat(root.resolve("src/main/kotlin/b/d/Foo.kt").readText()).isEqualTo("package b.d\nimport x.a.b.c.Other\n")
        assertThat(root.resolve("src/main/kotlin/x/a/b/c/Other.kt").readText()).isEqualTo("package x.a.b.c\nval path = \"src/main/kotlin/x/a/b/c\"\n")
    }

    @Test
    fun `a single segment package leaves unrelated words alone`(@TempDir root: Path) {

        root.file("src/main/kotlin/a/Foo.kt", "package a\n// this is a test\nval a = \"text\"\nval length = a.length\n")
        val project = Project.jvm(root)

        ProjectMigration.changePackageName(from = "a", to = "b.c").applyTo(project)

        assertThat(root.resolve("src/main/kotlin/b/c/Foo.kt").readText()).isEqualTo("package b.c\n// this is a test\nval a = \"text\"\nval length = a.length\n")
    }

    @Test
    fun `a package with an excluded directory name as a segment is migrated`(@TempDir root: Path) {

        root.file("src/main/kotlin/x/gradle/y/Foo.kt", "package x.gradle.y\n")
        val project = Project.jvm(root)

        ProjectMigration.changePackageName(from = "x.gradle.y", to = "z").applyTo(project)

        assertThat(root.resolve("src/main/kotlin/z/Foo.kt").readText()).isEqualTo("package z\n")
    }

    private fun Path.file(relativePath: String, content: String) = resolve(relativePath).also { it.parent.createDirectories() }.writeText(content)
}
