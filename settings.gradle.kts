pluginManagement {
  repositories {
    google {
      mavenContent { releasesOnly() }
      content {
        includeGroupByRegex("androidx.*")
        includeGroupByRegex("com\\.android.*")
        includeGroupByRegex("com\\.google.*")
      }
    }
    mavenCentral {
      mavenContent { releasesOnly() }
    }
    gradlePluginPortal {
      content {
        excludeGroupByRegex("androidx.*")
        excludeGroupByRegex("com\\.android.*")
      }
    }
  }
}

dependencyResolutionManagement {
  repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
  repositories {
    google {
      mavenContent { releasesOnly() }
      content {
        includeGroupByRegex("androidx.*")
        includeGroupByRegex("com\\.android.*")
        includeGroupByRegex("com\\.google.*")
      }
    }
    mavenCentral {
      mavenContent { releasesOnly() }
    }
  }
}

plugins {
  id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

rootProject.name = "NextTools"

include(":app")
include(":baselineprofile")
