package academy.cache

import io.netty.buffer.ByteBuf
import io.netty.buffer.ByteBufUtil
import io.netty.buffer.Unpooled
import org.openrs2.cache.Cache
import org.openrs2.crypto.SymmetricKey
import org.openrs2.cache.Js5Compression
import org.openrs2.cache.Js5Index
import org.openrs2.cache.Store
import java.nio.file.Paths

/** The 530 cache keeps loc definitions in archive 16, 256 to a group: group id >>> 8, file id & 0xff. */
const val LOCS = 16

/** Models are archive 7, a group (of one file) each. */
const val MODELS = 7

/** Obj (item) definitions are archive 19, 256 to a group the same way. */
const val OBJS = 19

/** NPC definitions are archive 18, 128 to a group: group id >>> 7, file id & 0x7f. */
const val NPCS = 18

/** Animation frames are archive 0, a group per frameset; their framebases archive 1, a group (of one file) each. */
const val FRAMES = 0
const val BASES = 1

/** Seq (animation) definitions are archive 20, 128 to a group: group id >>> 7, file id & 0x7f. */
const val SEQS = 20

/**
 * Applies [EDITS], [LOC_LOOKS], [NEW_LOCS], [POH_LOCS], [STYLE_LOCS], [STYLE_TEMPLATES], [NPC_EDITS], [NPC_STANCES], [NEW_NPCS], [NEW_MODELS], [NEW_OBJS], [NEW_SEQS], [NEW_ANIMS] [LOC_REMOVALS], [LOC_ADDITIONS] (their map icons on the world map too) and [GUIDE_ROWS] to the cache in place: `cache-edit [--dry-run] [cache dir]` (default server/data/cache).
 * Prints each loc's options before and after; without --dry-run it rewrites the changed groups, and OpenRS2 bumps
 * their versions and CRCs and the archive's reference table, so clients redownload exactly those groups. A loc
 * already in its edited state, or a new obj already added and unchanged in [NEW_OBJS], is left
 * alone, so rerunning is a no-op.
 */
fun main(args: Array<String>) {
    edits(args)
    // last, on the seqs as every other edit left them (Loops.kt)
    if (args.none { it.startsWith("--colours=") || it.startsWith("--compare=") }) editLoops(Paths.get(args.firstOrNull { !it.startsWith("--") } ?: "server/data/cache"), "--dry-run" in args)
}

private fun edits(args: Array<String>) {
    val dryRun = "--dry-run" in args
    // `--colours=<obj>`: the obj's inventory model and its face colours with counts, to pick a NewObj's recolour from; nothing is written
    args.firstOrNull { it.startsWith("--colours=") }?.let { arg ->
        val id = arg.substringAfter("=").toInt()
        Cache.open(Paths.get(args.first { !it.startsWith("--") })).use { cache ->
            val obj = Obj.decode(id, cache.read(OBJS, id ushr 8, id and 0xff).bytes())
            val model = obj.ops.first { it.first % WIDE == 1 }.let { (op, b) -> (if (op > WIDE) 0..3 else 0..1).fold(0) { v, i -> (v shl 8) or (b[i].toInt() and 0xff) } }
            val colours = modelColours(cache.read(MODELS, model, 0).bytes())
            println("obj $id ${obj.name}: model $model, colours ${colours.groupingBy { it }.eachCount()}, recolours ${obj.ops.filter { it.first == 40 }.map { it.second.toList() }}")
        }
        return
    }
    val root = Paths.get(args.firstOrNull { !it.startsWith("--") } ?: "server/data/cache")
    // `--compare=<other cache>`: every entry that differs from the other cache (Compare.kt); nothing is written
    args.firstOrNull { it.startsWith("--compare=") }?.let { compareCaches(root, Paths.get(it.substringAfter("="))); return }
    val changed = sortedMapOf<Int, ByteArray>()
    editObjs(root, dryRun)
    editMaps(root, dryRun)
    editWorldMap(root, dryRun)
    editRoomChunks(root, dryRun)
    editLocTurns(root, dryRun)
    editStyleTemplates(root, dryRun)
    editOsrsTextures(root, dryRun)
    editOsrsRegions(root, dryRun)
    editRs2013Squares(root, dryRun)
    editSynths(root, dryRun)
    editTobSynths(root, dryRun)
    editEarlySounds(root, dryRun)
    editRs575(root, dryRun)
    editRs601(root, dryRun)
    editStillBridges(root, dryRun)
    editWorldMapSquares(root, dryRun)
    editWorldMapLabels(root, dryRun)
    editMapIcons(root, dryRun)
    editInterfaces(root, dryRun)
    editInterfaceRows(root, dryRun)
    editContactWindow(root, dryRun)
    editVoidRewards(root, dryRun)
    editTexts(root, dryRun)
    editDuelScreens(root, dryRun)
    editShopTabs(root, dryRun)
    editGuides(root, dryRun)
    editStaffRunes(root, dryRun)
    editDgMusic(root, dryRun)
    editEarlyMusic(root, dryRun)
    editSpots(root, dryRun)
    editVarbits(root, dryRun)
    editQuestList(root, dryRun)
    val newObjs = sortedMapOf<Int, ByteArray>()
    val newModels = sortedMapOf<Int, ByteArray>()
    val newSeqs = sortedMapOf<Int, ByteArray>()
    val changedNpcs = sortedMapOf<Int, ByteArray>()
    val newBases = sortedMapOf<Int, ByteArray>()
    val newFrames = sortedMapOf<Int, Map<Int, ByteArray>>()
    val osrsModels = root.toAbsolutePath().parent.parent.parent.resolve("server/tools/cache/osrs") // the repo, from server/data/cache
    val academyModels = osrsModels.resolveSibling("models")

    openCache(root).use { cache ->
        fun read(id: Int): ByteArray = changed[id] ?: cache.read(LOCS, id ushr 8, id and 0xff).bytes()
        val allIds by lazy {
            cache.list(LOCS).asSequence().flatMap { g ->
                cache.list(LOCS, g.id).asSequence().map { (g.id shl 8) or it.id }
            }.toList()
        }

        for (edit in EDITS) {
            val ids = edit.ids + (edit.name?.let { name -> allIds.filter { Loc.decode(it, read(it)).name.equals(name, true) } } ?: emptyList())
            for (id in ids) {
                val loc = Loc.decode(id, read(id))
                val after = loc.options.map { opt ->
                    val key = edit.options.keys.firstOrNull { it.equals(opt, true) }
                    if (opt != null && key != null) edit.options[key] else opt
                }.mapIndexed { slot, opt -> if (slot in edit.slots) edit.slots[slot] else opt }
                if (after == loc.options) {
                    println("$id ${loc.name}: ${loc.options} (unchanged)")
                    continue
                }
                val bytes = loc.withOptions(after)
                val check = Loc.decode(id, bytes)
                check(check.options == after && check.rest() == loc.rest()) { "loc $id: re-encoding changed more than its options" }
                changed[id] = bytes
                println("$id ${loc.name}: ${loc.options} -> $after")
            }
        }

        for (edit in LOC_LOOKS) for (id in edit.ids) {
            val loc = Loc.decode(id, read(id))
            val from = Loc.decode(edit.from, read(edit.from))
            val bytes = loc.withLook(from)
            if (bytes.contentEquals(read(id))) {
                println("$id ${loc.name}: looks like ${edit.from} (unchanged)")
                continue
            }
            val check = Loc.decode(id, bytes)
            fun unlooked(l: Loc) = l.rest().filter { it.substringBefore(':').toInt() !in LOOK }
            check(check.look() == from.look() && check.options == loc.options && unlooked(check) == unlooked(loc)) { "loc $id: re-encoding changed more than its look" }
            changed[id] = bytes
            println("$id ${loc.name}: ${loc.look()} -> looks like ${edit.from}")
        }

        // multilocs' states pointed at other looks (C12_LOC_STATES, Drops2011.kt)
        for ((id, states) in C12_LOC_STATES) {
            val loc = Loc.decode(id, read(id))
            val bytes = loc.withStates(states)
            if (bytes.contentEquals(read(id))) {
                println("$id ${loc.name}: states $states (unchanged)")
                continue
            }
            val check = Loc.decode(id, bytes)
            check(states.all { (s, l) -> check.children[s] == l } && check.options == loc.options) { "loc $id: re-encoding changed more than its states" }
            changed[id] = bytes
            println("$id ${loc.name}: states $states")
        }

        // New locs go on the end of the archive as new objs do (the server counts locs as (last group) x 256 + (its last
        // file + 1)), the gap below one held by empty definitions (gapBelow); one already there by the same name is
        // rewritten only if changed
        val locIds = cache.ids(LOCS, 8)
        for (loc in (NEW_LOCS + POH_LOCS + STYLE_LOCS).sortedBy { it.id }) {
            val new = loc.id !in locIds
            if (new) for (gap in locIds.gapBelow(loc.id)) {
                changed[gap] = byteArrayOf(0)
                println("loc $gap: empty, holding the place")
            }
            locIds += loc.id
            val from = Loc.decode(loc.from, read(loc.from))
            val bytes = when {
                loc.restyle != null -> from.withModels(loc.restyle, loc.recolour)
                loc.reoption -> from.withOptions(loc.options)
                loc.keepLook -> from.withAnim(loc.anim!!)
                else -> from.lookalike(loc.name, loc.options, loc.models, loc.size, loc.anim, loc.scale, loc.shape, loc.sizeY, loc.recolour, loc.light, loc.interactive, loc.anySide)
            }
            val check = Loc.decode(loc.id, bytes)
            if (loc.restyle != null) check(check.name == from.name && check.options == from.options && check.models == from.models.map { loc.restyle[it] ?: it } &&
                check.recolour == loc.recolour.ifEmpty { from.recolour }) { "loc ${loc.id}: encoding" }
            else if (loc.reoption) check(check.name == from.name && check.name == loc.name && check.options == loc.options && check.models == from.models) { "loc ${loc.id}: encoding" }
            else check(check.name == loc.name && check.options == loc.options && check.models == loc.models && check.anim == loc.anim &&
                (loc.keepLook || (check.size == (loc.size to loc.sizeY) && check.recolour == loc.recolour))) { "loc ${loc.id}: encoding" }
            if (!new) {
                val have = read(loc.id)
                val name = Loc.decode(loc.id, have).name
                val expected = if (loc.restyle != null) from.name else loc.name
                check(name == expected || name == null) { "loc ${loc.id} is already $name, not $expected" }
                if (have.contentEquals(bytes)) {
                    println("loc ${loc.id} ${loc.name}: unchanged")
                    continue
                }
                changed[loc.id] = bytes
                println("loc ${loc.id} ${loc.name}: rebuilt")
                continue
            }
            changed[loc.id] = bytes
            println("loc ${loc.id} ${loc.name} (from ${loc.from}): new, models ${loc.models}, anim ${loc.anim}")
        }

        for (edit in NPC_EDITS) for (id in edit.ids) {
            val npc = Npc.decode(id, changedNpcs[id] ?: cache.read(NPCS, id ushr 7, id and 0x7f).bytes())
            if (npc.options.any { it.equals(edit.option, true) } != edit.remove) {
                println("npc $id ${npc.name}: ${npc.options} (unchanged)")
                continue
            }
            val after = npc.options.toMutableList()
            if (edit.remove) {
                after.replaceAll { if (it.equals(edit.option, true)) null else it }
            } else {
                val slot = npc.options.indexOfFirst { it == null }
                check(slot >= 0) { "npc $id: no empty option slot for ${edit.option}" }
                after[slot] = edit.option
            }
            val bytes = npc.withOptions(after)
            val check = Npc.decode(id, bytes)
            check(check.options == after && check.rest() == npc.rest()) { "npc $id: re-encoding changed more than its options" }
            changedNpcs[id] = bytes
            println("npc $id ${npc.name}: ${npc.options} -> $after")
        }

        for ((id, bas) in NPC_STANCES) {
            val before = changedNpcs[id] ?: cache.read(NPCS, id ushr 7, id and 0x7f).bytes()
            changedNpcs[id] = Npc.withStance(id, before, bas) ?: continue
            println("npc $id ${Npc.decode(id, before).name}: stands and walks as BAS $bas")
        }

        // New NPCs go on the end of the archive as new objs do (the server counts NPCs as (last group) x 128 + (its last
        // file + 1)), a gap held by an empty definition; one already there by the same name is rewritten only if changed.
        val npcIds = cache.ids(NPCS, 7)
        fun npcBytes(id: Int) = changedNpcs[id] ?: cache.read(NPCS, id ushr 7, id and 0x7f).bytes()
        for (npc in NEW_NPCS.sortedBy { it.id }) {
            val new = npc.id !in npcIds
            if (new) for (gap in npcIds.gapBelow(npc.id)) {
                changedNpcs[gap] = byteArrayOf(0)
                println("npc $gap: empty, holding the place")
            }
            npcIds += npc.id
            val bytes = Npc.lookalike(npc.id, npcBytes(npc.from), npc.name, npc.level, npc.scale, npc.recolour, npc.options, npc.look, npc.resize)
            check(Npc.decode(npc.id, bytes).name == npc.name) { "npc ${npc.id}: encoding" }
            if (!new) {
                val have = npcBytes(npc.id)
                val name = Npc.decode(npc.id, have).name
                check(name == npc.name || name == null) { "npc ${npc.id} is already $name, not ${npc.name}" }
                if (have.contentEquals(bytes)) {
                    println("npc ${npc.id} ${npc.name}: unchanged")
                    continue
                }
                changedNpcs[npc.id] = bytes
                println("npc ${npc.id} ${npc.name}: rebuilt")
                continue
            }
            changedNpcs[npc.id] = bytes
            println("npc ${npc.id} ${npc.name} (looks like ${npc.from}): new, level ${npc.level}")
        }

        // New models: OSRS's, re-encoded; one already there with the same bytes is left alone
        val models = cache.list(MODELS).asSequence().map { it.id }.toSet()
        for (model in NEW_MODELS) {
            val source = model.file ?: "OSRS ${model.osrs}"
            val bytes = if (model.file != null) {
                java.nio.file.Files.readAllBytes(academyModels.resolve(model.file)).also {
                    check(it.size > 23 && it[it.size - 2] == 0xff.toByte() && it[it.size - 1] == 0xff.toByte()) { "${model.file}: not a 530 (ff ff) model" }
                }
            } else OsrsModel.to530(Pieces.read(osrsModels.resolve("${model.osrs}.dat")), model.labels)
            if (model.id in models) {
                val have = cache.read(MODELS, model.id, 0).bytes()
                if (have.contentEquals(bytes)) {
                    println("model ${model.id} ($source): unchanged")
                    continue
                }
                // a model built here (tools/cache/models) is its file: an edited file replaces what an earlier run put in
                if (model.file != null) {
                    newModels[model.id] = bytes
                    println("model ${model.id} ($source): rebuilt from its file")
                    continue
                }
                // the same model as an earlier run put in but for its hidden faces (OsrsModel's alpha 254 to 255)
                check(have.size == bytes.size && have.indices.all { have[it] == bytes[it] || (have[it] == 254.toByte() && bytes[it] == 255.toByte()) }) {
                    "model ${model.id} is already another model"
                }
                newModels[model.id] = bytes
                println("model ${model.id} ($source): rebuilt, its hidden faces hidden")
                continue
            }
            newModels[model.id] = bytes
            println("model ${model.id} ($source): new, ${bytes.size} bytes")
        }
        // 530's (or 575's) own models flattened and recoloured (FlatModel.kt): rebuilt from their source each run, so a palette edit replaces the last
        for (model in KING_FLAT_MODELS + SIX_FLAT_MODELS + ZAROS_FLAT_MODELS) {
            val source = if (model.rs575) Pieces.read(academyModels.resolveSibling("rs575/model/${model.from}.dat"))
                else cache.read(MODELS, model.from, 0).bytes()
            val bytes = model.encode(source)
            val build = if (model.rs575) 575 else 530
            if (model.id in models && cache.read(MODELS, model.id, 0).bytes().contentEquals(bytes)) {
                println("model ${model.id} ($build ${model.from}, flat): unchanged")
                continue
            }
            newModels[model.id] = bytes
            println("model ${model.id} ($build ${model.from}, flat): ${if (model.id in models) "rebuilt" else "new"}, ${bytes.size} bytes")
        }

        // New objs go on the end of the archive: the server and client count objs as (last group) x 256 + (its last
        // file + 1), and a gap left for another branch's ids is held by an empty obj (530's "null"), which that
        // branch's obj then replaces. One already there by the same name is rebuilt from its definition and rewritten
        // only if that changed it (its look, options or params edited since).
        val objIds = cache.ids(OBJS, 8)
        fun objBytes(id: Int) = cache.read(OBJS, id ushr 8, id and 0xff).bytes()
        for (obj in NEW_OBJS.sortedBy { it.id }) {
            val new = obj.id !in objIds
            if (new) for (gap in objIds.gapBelow(obj.id)) {
                newObjs[gap] = byteArrayOf(0)
                println("obj $gap: empty, holding the place")
            }
            objIds += obj.id
            val from = Obj.decode(obj.from, objBytes(obj.from))
            var bytes = from.lookalike(obj.name, obj.options, obj.members, obj.ground)
            if (obj.wearable) bytes = Obj.decode(obj.id, bytes).withWornModels(from)
            if (obj.osrs != null) bytes = Obj.decode(obj.id, bytes).withOsrsLook(obj.osrs)
            if (obj.recolour.isNotEmpty()) bytes = Obj.decode(obj.id, bytes).withRecolour(obj.recolour)
            if (obj.value != null) bytes = Obj.decode(obj.id, bytes).withValue(obj.value)
            if (obj.params.isNotEmpty()) bytes = Obj.decode(obj.id, bytes).withParams(obj.params)
            if (obj.stockMarket) bytes = Obj.decode(obj.id, bytes).withStockMarket()
            if (obj.stack.isNotEmpty() || obj.stackable) bytes = Obj.decode(obj.id, bytes).withStack(obj.stack)
            if (obj.id in NOTED) bytes = Obj.decode(obj.id, bytes).withNote(FIRST_NOTE + NOTED.indexOf(obj.id))
            val check = Obj.decode(obj.id, bytes)
            check(check.name == obj.name && check.options == obj.options && check.params == obj.params) { "obj ${obj.id}: encoding" }
            if (!new) {
                val have = newObjs[obj.id] ?: objBytes(obj.id)
                val name = Obj.decode(obj.id, have).name
                check(name == obj.name || name == null) { "obj ${obj.id} is already $name, not ${obj.name}" }
                if (have.contentEquals(bytes)) {
                    println("obj ${obj.id} ${obj.name}: ${obj.options} (unchanged)")
                    continue
                }
                newObjs[obj.id] = bytes
                println("obj ${obj.id} ${obj.name}: rebuilt, ${obj.options}, params ${obj.params}")
                continue
            }
            newObjs[obj.id] = bytes
            println("obj ${obj.id} ${obj.name} (looks like ${obj.from}): new, ${obj.options}")
        }

        // Notes: the obj it is of (opcode 97) on 530's note paper (98: obj 799), all a noted obj's definition holds
        for ((n, of) in NOTED.withIndex()) {
            val id = FIRST_NOTE + n
            check(of in objIds && id in objIds) { "note $id of $of: no such obj" }
            val bytes = byteArrayOf(97, (of ushr 8).toByte(), of.toByte(), 98, (799 ushr 8).toByte(), 799.toByte(), 0)
            val have = newObjs[id] ?: objBytes(id)
            if (have.contentEquals(bytes)) { println("obj $id: note of $of (unchanged)"); continue }
            check(have.size == 1) { "obj $id is already another obj" }
            newObjs[id] = bytes
            println("obj $id: note of $of")
        }

        // New seqs: a copy of another with the obj in hand changed; one already there with the same bytes is left alone
        for (seq in NEW_SEQS) {
            val bytes = cache.read(SEQS, seq.from ushr 7, seq.from and 0x7f).bytes()
            check(bytes[0] == 7.toByte() && bytes[3] == 6.toByte()) { "seq ${seq.from} doesn't open with its hands (opcodes 7 and 6)" }
            for (at in listOf(1, 4)) { bytes[at] = (seq.hands ushr 8).toByte(); bytes[at + 1] = seq.hands.toByte() }
            if (cache.exists(SEQS, seq.id ushr 7, seq.id and 0x7f)) {
                check(cache.read(SEQS, seq.id ushr 7, seq.id and 0x7f).bytes().contentEquals(bytes)) { "seq ${seq.id} is already another seq" }
                println("seq ${seq.id} (${seq.from} holding ${seq.hands}): unchanged")
                continue
            }
            newSeqs[seq.id] = bytes
            println("seq ${seq.id} (${seq.from} holding ${seq.hands}): new")
        }

        // OSRS animations: framebase, frames and seq; each already there with the same bytes is left alone
        for (anim in NEW_ANIMS) {
            val dir = osrsModels.resolve(anim.dir ?: "seq${anim.osrs}")
            val osrsBase = Pieces.read(dir.resolve("base.dat"))
            val base = Anim.base(osrsBase, anim.labels)
            val types = Anim.types(osrsBase)
            val files = Pieces.ids(dir)
            val osrsSeq = Pieces.read(dir.resolve("seq.dat"))
            val decoded = files.associateWith { Anim.decode(Pieces.read(dir.resolve("$it.dat"))) }
            if (anim.halfTurns.isNotEmpty()) {
                val order = Anim.seqFiles(osrsSeq)
                check(order.toSet().size == order.size && order.toSet() == files.toSet()) { "seq ${anim.osrs}: its frames aren't each of seq${anim.osrs}/ once" }
                Anim.unwrap(order.map { decoded.getValue(it) }, anim.halfTurns)
            }
            val frames = files.associateWith { Anim.encode(decoded.getValue(it), anim.base, types) }
            val seq = Anim.seq(osrsSeq, anim.frameset, anim.sounds, anim.moves)
            fun same(archive: Int, group: Int, file: Int, bytes: ByteArray, what: String): Boolean {
                if (!cache.exists(archive, group, file)) return false
                check(cache.read(archive, group, file).bytes().contentEquals(bytes)) { "$what is already another" }
                return true
            }
            if (!same(BASES, anim.base, 0, base, "framebase ${anim.base}")) newBases[anim.base] = base
            // the frames are rewritten when this tool's own conversion of them changed (a group of other files stops it)
            val rebuilt = frames.keys.all { cache.exists(FRAMES, anim.frameset, it) } && cache.list(FRAMES, anim.frameset).asSequence().count() == frames.size
            check(rebuilt || !cache.exists(FRAMES, anim.frameset)) { "frame group ${anim.frameset} is already another" }
            if (!frames.all { (f, b) -> cache.exists(FRAMES, anim.frameset, f) && cache.read(FRAMES, anim.frameset, f).bytes().contentEquals(b) }) newFrames[anim.frameset] = frames
            if (!same(SEQS, anim.seq ushr 7, anim.seq and 0x7f, seq, "seq ${anim.seq}")) newSeqs[anim.seq] = seq
            println("seq ${anim.seq} (${if (anim.dir != null) "RS 2013" else "OSRS"} ${anim.osrs}, ${frames.size} frames in group ${anim.frameset}, framebase ${anim.base}): " +
                if (anim.base in newBases || anim.seq in newSeqs) "new" else if (anim.frameset in newFrames) "frames rebuilt" else "unchanged")
        }

        if (dryRun || (changed.isEmpty() && newObjs.isEmpty() && newModels.isEmpty() && newSeqs.isEmpty() && changedNpcs.isEmpty() && newBases.isEmpty() && newFrames.isEmpty())) {
            println(if (dryRun) "dry run: ${changed.size} locs and ${changedNpcs.size} npcs would change, ${newObjs.size} objs, ${newModels.size} models, ${newSeqs.size} seqs and ${newFrames.size} framesets would be added" else "nothing to change")
            return
        }
        for ((id, bytes) in changed) cache.write(LOCS, id ushr 8, id and 0xff, Unpooled.wrappedBuffer(bytes))
        for ((id, bytes) in newObjs) cache.write(OBJS, id ushr 8, id and 0xff, Unpooled.wrappedBuffer(bytes))
        for ((id, bytes) in newModels) cache.writeModel(id, bytes)
        for ((id, bytes) in changedNpcs) cache.write(NPCS, id ushr 7, id and 0x7f, Unpooled.wrappedBuffer(bytes))
        for ((id, bytes) in newSeqs) cache.write(SEQS, id ushr 7, id and 0x7f, Unpooled.wrappedBuffer(bytes))
        for ((id, bytes) in newBases) cache.write(BASES, id, 0, Unpooled.wrappedBuffer(bytes))
        for ((group, frames) in newFrames) for ((file, bytes) in frames) cache.write(FRAMES, group, file, Unpooled.wrappedBuffer(bytes))
    }

    Store.open(root).use { store ->
        for ((archive, ids) in listOf(LOCS to changed.keys, OBJS to newObjs.keys, MODELS to newModels.keys.map { it shl 8 }, // a model is its own group: x 256 undoes the loop's >>> 8
                SEQS to newSeqs.keys.map { (it ushr 7) shl 8 }, NPCS to changedNpcs.keys.map { (it ushr 7) shl 8 }, // 128 seqs or npcs to a group
                BASES to newBases.keys.map { it shl 8 }, FRAMES to newFrames.keys.map { it shl 8 })) {
            if (ids.isEmpty()) continue
            val index = store.read(Store.ARCHIVESET, archive).use { Js5Compression.uncompress(it).use(Js5Index::read) }
            println("archive $archive reference table now version ${index.version}")
            for (group in ids.map { it ushr 8 }.toSortedSet()) {
                val entry = index[group]!!
                println("group $archive/$group: version ${entry.version}, crc ${"%08x".format(entry.checksum)}")
            }
        }
    }
}

/** Applies [OBJ_EDITS], [ITEM_OPTION_EDITS] and [TOOL_OPS]: each sets inventory option slots and sets or removes params of some objs; an obj already in its edited state is left alone. */
fun editObjs(root: java.nio.file.Path, dryRun: Boolean) {
    val changed = sortedMapOf<Int, ByteArray>()
    openCache(root).use { cache ->
        for (edit in OBJ_EDITS + ITEM_OPTION_EDITS + TOOL_OPS) for (id in edit.ids) {
            val obj = Obj.decode(id, changed[id] ?: cache.read(OBJS, id ushr 8, id and 0xff).bytes())
            val after = obj.options.mapIndexed { slot, opt -> if (slot in edit.options) edit.options[slot] else opt }
            val params: Map<Int, Any> = (obj.params + edit.params).mapNotNull { (k, v) -> v?.let { k to it } }.toMap()
            val name = edit.name ?: obj.name
            val flag = edit.stockMarket && obj.ops.none { it.first == 65 }
            val moved = edit.femaleShift != null && edit.femaleShift != obj.femaleShift
            if (after == obj.options && params == obj.params && name == obj.name && !flag && !moved) {
                println("obj $id ${obj.name}: ${obj.options} (unchanged)")
                continue
            }
            var bytes = Obj.decode(id, obj.withOptions(after)).withParams(params)
            if (name != obj.name) bytes = Obj.decode(id, bytes).withName(name!!)
            if (flag) bytes = Obj.decode(id, bytes).withStockMarket()
            if (moved) bytes = Obj.decode(id, bytes).withFemaleShift(edit.femaleShift!!)
            val check = Obj.decode(id, bytes)
            check(check.options == after && check.params == params && check.name == name) { "obj $id: re-encoding" }
            fun rest(o: Obj) = o.rest().filter { !it.startsWith("249:") && !it.startsWith("2:") && !it.startsWith("65:") && !(moved && it.startsWith("126:")) }
            check(rest(check) == rest(obj)) { "obj $id: re-encoding changed more than its name, options, params, exchange flag and woman's shift" }
            changed[id] = bytes
            println("obj $id ${obj.name}: ${obj.options} -> $after" + (if (params != obj.params) ", params ${edit.params}" else "") + (if (name != obj.name) ", named $name" else "") + (if (flag) ", on the exchange" else "") + if (moved) ", the woman's moved ${obj.femaleShift} -> ${edit.femaleShift}" else "")
        }
        if (dryRun || changed.isEmpty()) {
            println(if (dryRun) "dry run: ${changed.size} objs would change" else "no objs to change")
            return
        }
        for ((id, bytes) in changed) cache.write(OBJS, id ushr 8, id and 0xff, Unpooled.wrappedBuffer(bytes))
    }
}

/** IF1 interfaces are archive 3, a group per interface and a file per component. */
const val INTERFACES = 3

/** Applies [IF_COMPARES]: each sets one CS1 comparison's operand of an IF1 component; one already set is left alone. */
fun editInterfaces(root: java.nio.file.Path, dryRun: Boolean) {
    openCache(root).use { cache ->
        for (edit in IF_COMPARES) {
            val bytes = cache.read(INTERFACES, edit.iface, edit.component).bytes()
            // IF1: type, button type, client code (2), x, y, width, height (2 each), alpha, two overlayers (2 each), then
            // the comparison count and each comparison's opcode (1) and operand (2)
            check(bytes[0] != 0xff.toByte() && edit.index < (bytes[17].toInt() and 0xff)) { "interface ${edit.iface}:${edit.component}: no IF1 comparison ${edit.index}" }
            val at = 18 + edit.index * 3 + 1
            val was = ((bytes[at].toInt() and 0xff) shl 8) or (bytes[at + 1].toInt() and 0xff)
            if (was == edit.operand) {
                println("interface ${edit.iface}:${edit.component} comparison ${edit.index}: ${edit.operand} (unchanged)")
                continue
            }
            println("interface ${edit.iface}:${edit.component} comparison ${edit.index}: $was -> ${edit.operand}")
            if (dryRun) continue
            bytes[at] = (edit.operand ushr 8).toByte()
            bytes[at + 1] = edit.operand.toByte()
            cache.write(INTERFACES, edit.iface, edit.component, Unpooled.wrappedBuffer(bytes))
        }
    }
}

/** Varbits are archive 22, 1024 to a group: group id >>> 10, file id & 0x3ff. */
const val VARBITS = 22

/** Applies [NEW_VARBITS] (opcode 1: varp, low bit, high bit); one already so is left alone, one defined otherwise stops the tool. */
fun editVarbits(root: java.nio.file.Path, dryRun: Boolean) {
    openCache(root).use { cache ->
        for (v in NEW_VARBITS) {
            check(v.id > 5825 && v.low in 0..31 && v.high in v.low..31) { "varbit ${v.id}: not a new varbit's id or bits" }
            val bytes = byteArrayOf(1, (v.varp ushr 8).toByte(), v.varp.toByte(), v.low.toByte(), v.high.toByte(), 0)
            if (cache.exists(VARBITS, v.id ushr 10, v.id and 0x3ff)) {
                val have = cache.read(VARBITS, v.id ushr 10, v.id and 0x3ff).bytes()
                if (have.contentEquals(bytes)) { println("varbit ${v.id} (unchanged)"); continue }
                check(have.size <= 1) { "varbit ${v.id} is already another" }
            }
            println("varbit ${v.id}: varp ${v.varp} bits ${v.low}-${v.high}")
            if (!dryRun) cache.write(VARBITS, v.id ushr 10, v.id and 0x3ff, Unpooled.wrappedBuffer(bytes))
        }
    }
}

/**
 * The cache, holding up to 65,536 groups unpacked: with OpenRS2's default 1,024, a group a step created and then wrote
 * past 1,024 others reads as missing ("Archive 16 group 209 is missing") when the step comes back to it, as a build from
 * the first cache does.
 */
fun openCache(root: java.nio.file.Path): Cache = Cache.open(root, io.netty.buffer.ByteBufAllocator.DEFAULT, 1 shl 16)

/** The ids of definition archive [archive], [shift] bits of each its file within a group. */
fun Cache.ids(archive: Int, shift: Int): java.util.TreeSet<Int> =
    list(archive).asSequence().flatMapTo(java.util.TreeSet()) { g -> list(archive, g.id).asSequence().map { (g.id shl shift) or it.id } }

/**
 * The ids a new definition at [id] leaves empty below it: from the highest of these ids under it. On the archive's end
 * that is the gap the server and client would count over, held by empty definitions (530's "null"); below a later
 * step's ids (a port's, a map pack's) it is the same gap as when this definition was first put on the end.
 */
fun java.util.TreeSet<Int>.gapBelow(id: Int): IntRange = ((lower(id) ?: -1) + 1) until id

fun ByteBuf.bytes(): ByteArray = try { ByteBufUtil.getBytes(this) } finally { release() }

fun Cache.readOrNull(archive: Int, group: Int, file: Int): ByteArray? = if (exists(archive, group, file)) read(archive, group, file).bytes() else null

/** A map group ("m50_50", "l50_50"), or null where there is none. */
fun Cache.mapOrNull(group: String, key: SymmetricKey): ByteArray? = if (exists(MAPS, group)) read(MAPS, group, 0, key).bytes() else null

private inline fun <T> ByteBuf.use(block: (ByteBuf) -> T): T = try { block(this) } finally { release() }

/** A 530 model's face colours, by the client's RawModel.decodeNew / decodeOld layouts. */
fun modelColours(m: ByteArray): List<Int> {
    fun u8(i: Int) = m[i].toInt() and 0xff
    fun u16(i: Int) = (u8(i) shl 8) or u8(i + 1)
    var offset: Int
    val faces: Int
    if (u8(m.size - 2) == 0xff && u8(m.size - 1) == 0xff) {
        val f = m.size - 23
        val verts = u16(f); faces = u16(f + 2); val textured = u8(f + 4); val info = u8(f + 5) and 1
        val priority = u8(f + 6); val alpha = u8(f + 7); val bones = u8(f + 8); val textures = u8(f + 9); val vbones = u8(f + 10)
        val indexLen = u16(f + 17); val texLen = u16(f + 19)
        offset = textured + verts
        if (info == 1) offset += faces
        offset += faces
        if (priority == 255) offset += faces
        if (bones == 1) offset += faces
        if (vbones == 1) offset += verts
        if (alpha == 1) offset += faces
        offset += indexLen
        if (textures == 1) offset += faces * 2
        offset += texLen
    } else {
        val f = m.size - 18
        val verts = u16(f); faces = u16(f + 2); val info = u8(f + 5); val priority = u8(f + 6); val alpha = u8(f + 7)
        val bones = u8(f + 8); val vbones = u8(f + 9); val indexLen = u16(f + 16)
        offset = verts + faces
        if (priority == 255) offset += faces
        if (bones == 1) offset += faces
        if (info == 1) offset += faces
        if (vbones == 1) offset += verts
        if (alpha == 1) offset += faces
        offset += indexLen
    }
    return List(faces) { u16(offset + it * 2) }
}
