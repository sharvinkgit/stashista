package com.stashista.core.share

import android.util.JsonReader
import android.util.JsonToken

/**
 * One object. A repeated name throws: two readers could otherwise see two different links. So do more than [maxNames] names:
 * all names seen are kept in memory, and an object of a stranger could hold millions.
 */
internal inline fun JsonReader.eachField(maxNames: Int = Int.MAX_VALUE, onValue: (String) -> Unit) {
    val seen = HashSet<String>()
    beginObject()
    while (hasNext()) {
        val name = nextName()
        check(seen.add(name) && seen.size <= maxNames)
        onValue(name)
    }
    endObject()
}

internal fun JsonReader.string(): String {
    check(peek() == JsonToken.STRING) // nextString() would also accept a number
    return nextString()
}

internal fun JsonReader.int(): Int {
    check(peek() == JsonToken.NUMBER) // nextInt() would also accept a string
    return nextInt()
}
