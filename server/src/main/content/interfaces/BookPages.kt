package content.interfaces

/** [text] in lines of at most [width] characters, broken between words. */
fun wrapWords(text: String, width: Int): List<String> {
    val lines = ArrayList<String>()
    var line = ""
    for (word in text.split(' ')) {
        if (line.isNotEmpty() && line.length + 1 + word.length > width) { lines.add(line); line = word }
        else line = if (line.isEmpty()) word else "$line $word"
    }
    if (line.isNotEmpty()) lines.add(line)
    return lines
}

/** [lines] on the 11-line book (49), two pages a spread: children 55 to 65 on the left, 66 to 76 on the right. */
fun bookPages(lines: List<String>): Array<PageSet> = lines.chunked(22).map { spread ->
    PageSet(Page(*spread.take(11).mapIndexed { i, l -> BookLine(l, 55 + i) }.toTypedArray()),
        Page(*spread.drop(11).mapIndexed { i, l -> BookLine(l, 66 + i) }.toTypedArray()))
}.toTypedArray()
