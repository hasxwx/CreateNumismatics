pluginManagement {
    repositories {
        maven("https://maven.fabricmc.net/")
        maven("https://maven.architectury.dev/")
        maven("https://maven.neoforged.net/releases")
        // Forge maven hosts the MCP/Forge tooling (installertools, mcinjector, DiffPatch) that
        // architectury-loom pulls in transitively; without it the buildscript classpath fails to resolve.
        maven("https://maven.minecraftforge.net/")
        gradlePluginPortal()
    }
}

include("common")
//include("fabric")
include("neoforge")

rootProject.name = "create-numismatics"
