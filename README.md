# Tools

A collection of development tools.

## Requirements

1. Java 23 (neither below nor above).

## How to

### Build the project (incrementally)

```bash
just build

```

### Rebuild the project (without caches)

```bash
just rebuild

```

### Upgrade the Gradle wrapper to the latest available version

```bash
just updateGradle

```

### Update all dependencies if more recent versions exist, and remove unused ones (it will update `gradle/libs.versions.toml`)

```bash
just updateDependencies

```

### Publish the libraries to the local Maven repository

```bash
just publishLibraries

```

### Migrate a JVM package

Run the package migrator with an explicit root and one mapping, for example `--project /path/to/project --from com.example.old --to com.example.new`. It checks for collisions before editing sources and stages originals under the project root. If the process is interrupted, inspect any remaining `.package-migration-*` directory before running it again.
