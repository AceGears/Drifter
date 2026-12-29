pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "Drifter"

include(":app")
include(":core:model")
include(":core:common")
include(":core:designsystem")
include(":core:database")
include(":core:datastore")
include(":core:testing")
include(":media:dsp")
include(":media:library")
include(":media:playback")
include(":media:export")
include(":media:capture")
include(":feature:musicplayer")
include(":feature:settings")
include(":feature:widgets")
include(":feature:videoplayer")
include(":feature:export")
include(":feature:musiceditor")
include(":feature:videoeditor")
include(":feature:capture")
include(":feature:visualizer")
