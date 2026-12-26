package core

import core.plugin.ClassScanner
import io.github.classgraph.ClassGraph
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class ClassScannerTest {
    @Test fun theLobbiesLoadThroughTheirDelegatingClassesAndNoContentClassLacksAConstructor() {
        // Given a scan of the two minigames whose lobbies are Kotlin objects, and Daemonheim, whose bosses make behaviours of their own
        ClassGraph().enableClassInfo().acceptPackages("content.minigame.fistofguthix", "content.minigame.stealingcreation", "content.minigame.dungeoneering").scan().use { scan ->
            // When the scanner lists the content classes startup will instantiate
            val classes = ClassScanner.contentClasses(scan)
            val names = classes.map { it.simpleName }
            // Then the objects are not among them, the classes that delegate to them are, and each can be constructed
            for (o in listOf("FogLobby", "FogWaitingRoom", "StealingCreationLobby")) {
                assertFalse(o in names, "$o is an object: newInstance on it throws IllegalAccessException")
                assertTrue("${o}Plugin" in names, "${o}Plugin registers $o")
            }
            for (c in classes) c.loadClass().getConstructor() // throws for a class startup could not construct
        }
    }

    /** The boot's scan reads the server's own packages only: every class the server compiles is in one of them or in no
     *  package, and those in no package are found (the libraries in the jar know nothing of the server's types). */
    @Test fun theBootsScanCoversEveryClassOfTheServer() {
        val classes = java.io.File(ClassScanner::class.java.protectionDomain.codeSource.location.toURI())
        val tops = classes.listFiles()!!.filter { it.isDirectory && it.walk().any { f -> f.name.endsWith(".class") } }.map { it.name }
        assertTrue(tops.isNotEmpty() && ClassScanner.PACKAGES.toSet().containsAll(tops), "packages outside the scan: ${tops - ClassScanner.PACKAGES.toSet()}")
        ClassScanner.scanAhead().join()
        ClassScanner.scanResults.use { scan ->
            val names = scan.getClassesImplementing("core.api.ContentInterface").names
            assertTrue(names.containsAll(listOf("SummoningTabListener", "CarvedEvilTurnipListener")), "the listeners in no package")
            assertTrue(names.any { it.startsWith("content.") } && scan.getClassesWithAnnotation("core.plugin.Initializable").isNotEmpty())
        }
    }
}
