pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories { google(); mavenCentral() }
}
rootProject.name = "YANIS"
include(":app")
include(":handisport")
// Applis créées par l'atelier : une seule à la fois, pour qu'aucune ne puisse gêner la compilation de YANIS.
providers.gradleProperty("creation").orNull?.let { name ->
    require(Regex("[a-z][a-z0-9]{1,30}").matches(name)) { "Nom d'appli invalide : $name" }
    include(":creation")
    project(":creation").projectDir = file("creations/$name")
}
