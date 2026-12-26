"""Faults of TeaVM 0.17.1, mended in its own source: patch.py SOURCES.jar... OUT_DIR writes the files to compile ahead
of its classes. An edit that no longer fits stops the build: TeaVM has changed there, so see whether it is still needed."""
import pathlib, sys, zipfile

PATCHES = {
    # a thread's saved stack grew through Array.newInstance, which may itself save the stack: past its first size it called
    # itself without end
    "org/teavm/runtime/Fiber.java": [
        ("objectValues = Arrays.copyOf(objectValues, objectValues.length * 3 / 2);",
         "var grown = new Object[objectValues.length * 2]; for (var i = 0; i < objectValues.length; ++i) { grown[i] = objectValues[i]; } objectValues = grown;"),
        # a thread was marked as suspending before the call that suspends it was set up. In that state any method that may
        # block returns at once, so whatever that call did through one was skipped: a thread that waited for a lock was
        # not put in its queue, and a POST was not sent, whenever some class in the program had a blocking Queue.add or
        # OutputStream.write
        ("""        fiber.state = STATE_SUSPENDING;
        pendingCall.callback = new AsyncCallbackImpl(pendingCall, javaThread, fiber);
        call.run(pendingCall.callback);
""", """        pendingCall.callback = new AsyncCallbackImpl(pendingCall, javaThread, fiber);
        call.run(pendingCall.callback);
        fiber.state = STATE_SUSPENDING;
"""),
    ],
    # a field with an annotation and no generic type (an @Inject one) failed the compile
    "org/teavm/backend/wasm/intrinsics/reflection/ReflectionMetadataGenerator.java": [
        ("generateGenericType(builder, cls, null, genericType);",
         "if (genericType == null) { builder.nullConst(WasmType.STRUCT); } else { generateGenericType(builder, cls, null, genericType); }"),
    ],
    # java.nio.file named a relative path from the root, not from the working folder as java.io does
    "org/teavm/runtime/fs/memory/InMemoryVirtualFileSystem.java": [
        ("return new VirtualFileImpl(this, path);",
         'return new VirtualFileImpl(this, path.isEmpty() || path.startsWith("/") ? path : userDir + (userDir.endsWith("/") ? "" : "/") + path);'),
    ],
    # Properties.store asks for a charset by an old name TeaVM does not know
    "org/teavm/classlib/java/util/TProperties.java": [('"ISO8859_1"', '"ISO-8859-1"')],
    # removeIf and replaceAll went through the iterator, which cannot change this list, so each threw once it had something to do
    "org/teavm/classlib/java/util/concurrent/TCopyOnWriteArrayList.java": [
        ("""    @Override
    public boolean retainAll(TCollection<?> c) {
        Objects.requireNonNull(c);
""", """    @Override
    public boolean removeIf(java.util.function.Predicate<? super E> filter) {
        var from = array;
        var kept = newElementArray(from.length);
        int count = 0;
        for (var e : from) {
            if (!filter.test(e)) {
                kept[count++] = e;
            }
        }
        if (count == from.length) {
            return false;
        }
        array = Arrays.copyOf(kept, count);
        return true;
    }

    @Override
    public void replaceAll(org.teavm.classlib.java.util.function.TUnaryOperator<E> operator) {
        var copy = Arrays.copyOf(array, array.length);
        for (int i = 0; i < copy.length; i++) {
            copy[i] = operator.apply(copy[i]);
        }
        array = copy;
    }

    @Override
    public boolean retainAll(TCollection<?> c) {
        Objects.requireNonNull(c);
"""),
    ],
    # Every part of a text put together was appended as an object, a string and a constant too, so it asked for its text; some
    # object's text waits for a lock, and so every method that names what went wrong (each with an array index in it, by way
    # of the exception's class) was built to be stopped halfway and carried on: a third of the code, all that draws a frame too
    "org/teavm/classlib/impl/StringConcatFactorySubstitutor.java": [
        ("""        } else {
            type = ValueType.object("java.lang.Object");
        }
        MethodReference""", """        } else if (!type.equals(ValueType.object("java.lang.String"))) {
            type = ValueType.object("java.lang.Object");
        }
        MethodReference"""),
        ("""appendArgument(sb, ValueType.object("java.lang.Object"),
                    sb.getProgramEmitter().constant(acc.toString()));""", """appendArgument(sb, ValueType.object("java.lang.String"),
                    sb.getProgramEmitter().constant(acc.toString()));"""),
    ],
    # What sets up every class was one function of half a megabyte, and what fills their reflection another. Each runs once a load,
    # but Chrome keeps the compiled module from one load to the next: at about the fourth it found them worth its optimizing
    # compiler, which took gigabytes for functions of that length until the page crashed
    "org/teavm/backend/wasm/WasmGCTarget.java": [
        ("""        emitWasmFile(module, buildTarget, outputName, debugInfoBuilder);
    }
""", """        cutLongInitializers(module);
        emitWasmFile(module, buildTarget, outputName, debugInfoBuilder);
    }

    /** Cuts the compiler's own long functions, plain statements without a local, into parts they call one after another. */
    private static void cutLongInitializers(WasmModule module) {
        var functions = new java.util.ArrayList<WasmFunction>();
        module.functions.forEach(functions::add);
        for (var function : functions) {
            if (function.getJavaMethod() != null || function.getImportName() != null || !function.getLocalVariables().isEmpty()
                    || !function.getType().getParameterTypes().isEmpty() || !function.getType().getReturnTypes().isEmpty()
                    || function.getBody().calculateSize() <= 2000) {
                continue;
            }
            var parts = new java.util.ArrayList<WasmFunction>();
            WasmFunction part = null;
            int size = 0;
            for (var insn = function.getBody().getFirst(); insn != null;) {
                var next = insn.getNext();
                if (part == null) {
                    part = new WasmFunction(function.getType());
                    part.setName(function.getName() + "@" + parts.size());
                    parts.add(part);
                    size = 0;
                }
                insn.delete();
                part.getBody().add(insn);
                // after one of these nothing is left on the stack; were it otherwise, no browser would take the file
                if (++size >= 1000 && (insn instanceof org.teavm.backend.wasm.model.instruction.WasmStructSet
                        || insn instanceof org.teavm.backend.wasm.model.instruction.WasmSetGlobal
                        || insn instanceof org.teavm.backend.wasm.model.instruction.WasmCall
                        && ((org.teavm.backend.wasm.model.instruction.WasmCall) insn).getFunction().getType().getReturnTypes().isEmpty())) {
                    part = null;
                }
                insn = next;
            }
            for (var p : parts) {
                module.functions.add(p);
                function.getBody().builder().call(p);
            }
        }
    }
"""),
    ],
    "org/teavm/backend/wasm/generate/strings/WasmGCStringPool.java": [
        ("while (elementCount < 10000 && stringIterator.hasNext()) {", "while (elementCount < 1000 && stringIterator.hasNext()) {"),  # one such call is one statement
    ],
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
