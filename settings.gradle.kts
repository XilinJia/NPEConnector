pluginManagement {
    repositories {
//        mavenLocal()
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
//        mavenLocal()
        google()
        mavenCentral()
        maven(url = uri("https://jitpack.io"))
    }
}

rootProject.name = "NPEConnector"
include(":")

//  includeBuild("../PodciniLib") {
//      dependencySubstitution {
//          substitute(module("com.github.XilinJia:PodciniLib"))
//              .using(project(":"))
//      }
//  }
