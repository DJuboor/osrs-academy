package core

import core.plugin.ClassScanner
import io.github.classgraph.ClassGraph
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class ClassScannerTest {
    @Test fun theLobbiesLoadThroughTheirDelegatingClassesAndNoContentClassLacksAConstructor() {
        // Given a scan of the two minigames whose lobbies are Kotlin objects
        ClassGraph().enableClassInfo().acceptPackages("content.minigame.fistofguthix", "content.minigame.stealingcreation").scan().use { scan ->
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
}
