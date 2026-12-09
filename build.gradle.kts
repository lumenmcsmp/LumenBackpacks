plugins {
    id("net.fabricmc.fabric-loom") version "1.14-SNAPSHOT"
    `maven-publish`
}

group = "dev.lumenmc"
version = "${property("mod.version")}+${property("deps.minecraft")}"
base.archivesName = "lumenbackpacks"

dependencies {
    minecraft("com.mojang:minecraft:${property("deps.minecraft")}")
    implementation("net.fabricmc:fabric-loader:${property("deps.fabric_loader")}")
    implementation("net.fabricmc.fabric-api:fabric-api:${property("deps.fabric_api")}")
    // LumenUI: optional client-side GUI library (screen buttons, skin screen). Release jar in libs/, not committed.
    compileOnly(files("libs/lumenui-${property("deps.lumenui")}+${property("deps.minecraft")}.jar"))
    localRuntime(files("libs/lumenui-${property("deps.lumenui")}+${property("deps.minecraft")}.jar"))
    // Optional integrations (isolated classes, guarded by FabricLoader.isModLoaded). Release jars in libs/, not committed.
    compileOnly(files("libs/lumenenderchest-${property("deps.lumenenderchest")}+${property("deps.minecraft")}.jar"))
    localRuntime(files("libs/lumenenderchest-${property("deps.lumenenderchest")}+${property("deps.minecraft")}.jar"))
    // InvMove (optional, never a dependency): the "invmove" entrypoint class is only loaded by InvMove itself. Release jars in libs/, not committed.
    compileOnly(files("libs/invmove-0.9.6+26.3-fabric.jar"))
    compileOnly(files("libs/cloth-config-fabric-26.3.159.jar")) // InvMove's Module API mentions its types
    testImplementation(platform("org.junit:junit-bom:5.11.4"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.test { useJUnitPlatform() }

fabricApi {
    configureTests {
        createSourceSet = true
        modId = "lumenbackpacks-gametest"
        enableGameTests = false
        enableClientGameTests = false
        eula = true
        clearRunDirectory = true
    }
}

// the serverTest reads the synthetic claim written by tools/travelers_migrate.py
sourceSets["gametest"].resources.srcDir("src/test/resources")

java {
    withSourcesJar()
    sourceCompatibility = JavaVersion.VERSION_25
    targetCompatibility = JavaVersion.VERSION_25
}

tasks.processResources {
    inputs.property("version", project.version)
    filesMatching("fabric.mod.json") { expand("version" to project.version) }
}

loom {
    runs {
        create("serverTest") {
            server()
            name = "Server test"
            runDir = "build/servertest-run"
            source(sourceSets["gametest"])
            property("lumenbackpacks.servertest", "true")
            ideConfigGenerated(false)
        }
    }
}

// Headless dedicated-server test: real tick loop, exits non-zero on failure.
tasks.register("prepareServerTest") {
    val dir = layout.buildDirectory.dir("servertest-run")
    doFirst {
        val d = dir.get().asFile
        d.mkdirs()
        File(d, "eula.txt").writeText("eula=true\n")
        File(d, "server.properties").writeText(
            "online-mode=false\nlevel-type=minecraft\\:flat\nspawn-protection=0\nview-distance=4\n" +
            "simulation-distance=4\nspawn-monsters=false\nspawn-animals=false\ngenerate-structures=false\n" +
            "level-name=world\nmax-tick-time=-1\nserver-port=25900\n" +
            "generator-settings={\"biome\"\\:\"minecraft\\:plains\",\"layers\"\\:[{\"block\"\\:\"minecraft\\:bedrock\",\"height\"\\:1},{\"block\"\\:\"minecraft\\:dirt\",\"height\"\\:2},{\"block\"\\:\"minecraft\\:grass_block\",\"height\"\\:1}]}\n")
        File(d, "world").deleteRecursively()
        File(d, "config").deleteRecursively()
    }
}
tasks.matching { it.name == "runServerTest" }.configureEach { dependsOn("prepareServerTest") }
