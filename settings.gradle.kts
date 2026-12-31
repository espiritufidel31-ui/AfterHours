pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories { google(); mavenCentral(); maven("https://jitpack.io") { content { includeGroup("com.github.TeamNewPipe") } } }
}
rootProject.name = "AfterHours"
include(":app")
include(":catalog-core", ":source-probe")
include(":nextgen-visualizer")
