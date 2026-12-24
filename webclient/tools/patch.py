"""Faults of TeaVM 0.17.1, mended in its own source: patch.py SOURCES.jar... OUT_DIR writes the files to compile ahead
of its classes. An edit that no longer fits stops the build: TeaVM has changed there, so see whether it is still needed."""
import pathlib, sys, zipfile

PATCHES = {
    # a thread's saved stack grew through Array.newInstance, which may itself save the stack: past its first size it called
    # itself without end
    "org/teavm/runtime/Fiber.java": [
        ("objectValues = Arrays.copyOf(objectValues, objectValues.length * 3 / 2);",
         "var grown = new Object[objectValues.length * 2]; for (var i = 0; i < objectValues.length; ++i) { grown[i] = objectValues[i]; } objectValues = grown;"),
    ],
    # a field with an annotation and no generic type (an @Inject one) failed the compile
    "org/teavm/backend/wasm/intrinsics/reflection/ReflectionMetadataGenerator.java": [
        ("generateGenericType(builder, cls, null, genericType);",
         "if (genericType == null) { builder.nullConst(WasmType.STRUCT); } else { generateGenericType(builder, cls, null, genericType); }"),
    ],
    # a thread waiting for a lock was put in a java.util.Queue while already marked as suspending, a state in which any call
    # that may block returns at once: with one class in the program whose add() may (a synchronized one), it was never put
    # there and waited for ever. A list of the lock's own needs no such call
    "org/teavm/classlib/java/lang/TObject.java": [
        ("        Queue<PlatformRunnable> enteringThreads;\n", "        Entering enteringThreads, lastEntering;\n"),
        ("    static class Monitor {\n", "    static class Entering {\n        PlatformRunnable action;\n        Entering next;\n    }\n\n    static class Monitor {\n"),
        ("""        if (monitor.enteringThreads == null) {
            monitor.enteringThreads = new ArrayDeque<>();
        }
        monitor.enteringThreads.add(() -> {""", """        var entering = new Entering();
        if (monitor.enteringThreads == null) {
            monitor.enteringThreads = entering;
        } else {
            monitor.lastEntering.next = entering;
        }
        monitor.lastEntering = entering;
        entering.action = () -> {"""),
        ("""            o.monitor.count += count;
            callback.complete(null);
        });""", """            o.monitor.count += count;
            callback.complete(null);
        };"""),
        ("        if (monitor.enteringThreads != null && !monitor.enteringThreads.isEmpty()) {\n            EventQueue", "        if (monitor.enteringThreads != null) {\n            EventQueue"),
        ("""        if (monitor.enteringThreads != null && !monitor.enteringThreads.isEmpty()) {
            var enteringThreads = monitor.enteringThreads;
            PlatformRunnable r = enteringThreads.remove();
            if (enteringThreads.isEmpty()) {
                monitor.enteringThreads = null;
            }
            r.run();""", """        if (monitor.enteringThreads != null) {
            PlatformRunnable r = monitor.enteringThreads.action;
            monitor.enteringThreads = monitor.enteringThreads.next;
            r.run();"""),
        ("(monitor.enteringThreads == null || monitor.enteringThreads.isEmpty())", "monitor.enteringThreads == null"),
    ],
    # Properties.store asks for a charset by an old name TeaVM does not know
    "org/teavm/classlib/java/util/TProperties.java": [('"ISO8859_1"', '"ISO-8859-1"')],
}

out = pathlib.Path(sys.argv[-1])
sources = [zipfile.ZipFile(j) for j in sys.argv[1:-1]]
for name, edits in PATCHES.items():
    text = next(z.read(name).decode() for z in sources if name in z.namelist())
    for old, new in edits:
        assert text.count(old) == 1, f"{name}: the text to mend is there {text.count(old)} times"
        text = text.replace(old, new)
    (out / name).parent.mkdir(parents=True, exist_ok=True)
    (out / name).write_text(text)
